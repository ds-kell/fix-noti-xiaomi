package io.github.hypernotifyfix.core.adb

import android.net.ssl.SSLSockets
import android.os.Build
import androidx.annotation.RequiresApi
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.net.ssl.SSLSocket

class AdbPairingException(message: String) : IOException(message)

/** JNI bridge to libhyperadb (SPAKE2 + AES-128-GCM, BoringSSL). */
internal object PairingNative {
    val loaded: Boolean = runCatching { System.loadLibrary("hyperadb") }.isSuccess
    @JvmStatic external fun nativeCreate(password: ByteArray): Long
    @JvmStatic external fun nativeMsg(ptr: Long): ByteArray
    @JvmStatic external fun nativeInitCipher(ptr: Long, theirMsg: ByteArray): Boolean
    @JvmStatic external fun nativeEncrypt(ptr: Long, input: ByteArray): ByteArray?
    @JvmStatic external fun nativeDecrypt(ptr: Long, input: ByteArray): ByteArray?
    @JvmStatic external fun nativeDestroy(ptr: Long)
}

/**
 * Pairs with "Wireless debugging → Pair device with pairing code", like `adb pair host:port code`.
 * Protocol from AOSP adb pairing_connection; Kotlin structure ported from Shizuku (Apache License 2.0).
 * The TLS keying material comes from the public [SSLSockets.exportKeyingMaterial] (API 29+), so no
 * hidden Conscrypt API is needed.
 */
@RequiresApi(Build.VERSION_CODES.R)
object AdbPairing {
    private const val HEADER_VERSION: Byte = 1
    private const val TYPE_SPAKE2: Byte = 0
    private const val TYPE_PEER_INFO: Byte = 1
    private const val PEER_INFO_SIZE = 8192
    private const val MAX_PAYLOAD = PEER_INFO_SIZE * 2
    private const val EXPORTED_KEY_LABEL = "adb-label\u0000"
    private const val EXPORTED_KEY_SIZE = 64

    fun pair(host: String, port: Int, code: String, key: AdbKey) {
        if (!PairingNative.loaded) throw AdbPairingException("native pairing library missing")
        Socket().use { plain ->
            plain.connect(InetSocketAddress(host, port), 5_000)
            plain.tcpNoDelay = true
            plain.soTimeout = 15_000
            val tls = key.sslContext.socketFactory.createSocket(plain, host, port, true) as SSLSocket
            tls.use {
                tls.startHandshake()
                val input = DataInputStream(tls.inputStream)
                val output = DataOutputStream(tls.outputStream)
                val material = exportKeyingMaterial(tls) ?: throw AdbPairingException("no TLS keying material")
                val ctx = PairingNative.nativeCreate(code.toByteArray() + material)
                if (ctx == 0L) throw AdbPairingException("SPAKE2 init failed")
                try {
                    writePacket(output, TYPE_SPAKE2, PairingNative.nativeMsg(ctx))
                    val theirMsg = readPacket(input, TYPE_SPAKE2)
                    if (!PairingNative.nativeInitCipher(ctx, theirMsg)) throw AdbPairingException("wrong pairing code")
                    val peerInfo = ByteBuffer.allocate(PEER_INFO_SIZE).put(0.toByte() /* ADB_RSA_PUB_KEY */).put(key.adbPublicKey.copyOf(PEER_INFO_SIZE - 1)).array()
                    writePacket(output, TYPE_PEER_INFO, PairingNative.nativeEncrypt(ctx, peerInfo) ?: throw AdbPairingException("encrypt failed"))
                    val theirInfo = PairingNative.nativeDecrypt(ctx, readPacket(input, TYPE_PEER_INFO))
                        ?: throw AdbPairingException("wrong pairing code")
                    if (theirInfo.size != PEER_INFO_SIZE) throw AdbPairingException("bad peer info")
                } finally {
                    PairingNative.nativeDestroy(ctx)
                }
            }
        }
    }

    /** Public API from Android 12; Android 11 only has the platform Conscrypt method (may be blocked). */
    private fun exportKeyingMaterial(socket: SSLSocket): ByteArray? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) SSLSockets.exportKeyingMaterial(socket, EXPORTED_KEY_LABEL, null, EXPORTED_KEY_SIZE)
        else runCatching {
            Class.forName("com.android.org.conscrypt.Conscrypt")
                .getMethod("exportKeyingMaterial", SSLSocket::class.java, String::class.java, ByteArray::class.java, Int::class.javaPrimitiveType)
                .invoke(null, socket, EXPORTED_KEY_LABEL, null, EXPORTED_KEY_SIZE) as ByteArray?
        }.getOrNull()

    private fun writePacket(output: DataOutputStream, type: Byte, payload: ByteArray) {
        val header = ByteBuffer.allocate(6).order(ByteOrder.BIG_ENDIAN).put(HEADER_VERSION).put(type).putInt(payload.size).array()
        output.write(header); output.write(payload); output.flush()
    }

    private fun readPacket(input: DataInputStream, expected: Byte): ByteArray {
        val header = ByteArray(6).also(input::readFully)
        val buffer = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
        val version = buffer.get(); val type = buffer.get(); val size = buffer.int
        if (version != HEADER_VERSION || type != expected || size <= 0 || size > MAX_PAYLOAD) throw AdbPairingException("unexpected pairing packet")
        return ByteArray(size).also(input::readFully)
    }
}
