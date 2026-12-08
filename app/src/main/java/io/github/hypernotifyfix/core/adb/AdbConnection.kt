package io.github.hypernotifyfix.core.adb

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.net.ssl.SSLSocket

/** adb transport messages (AOSP adb/protocol.txt). Constants as in Shizuku's AdbProtocol. */
object AdbProtocol {
    const val A_CNXN = 0x4e584e43
    const val A_OPEN = 0x4e45504f
    const val A_OKAY = 0x59414b4f
    const val A_CLSE = 0x45534c43
    const val A_WRTE = 0x45545257
    const val A_AUTH = 0x48545541
    const val A_STLS = 0x534c5453
    const val A_VERSION = 0x01000000
    const val A_STLS_VERSION = 0x01000000
    const val MAX_DATA = 4096
    const val HEADER = 24

    fun encode(command: Int, arg0: Int, arg1: Int, data: ByteArray = ByteArray(0)): ByteArray {
        val buffer = ByteBuffer.allocate(HEADER + data.size).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(command).putInt(arg0).putInt(arg1).putInt(data.size)
        buffer.putInt(data.sumOf { it.toInt() and 0xff }).putInt(command xor -1)
        buffer.put(data)
        return buffer.array()
    }

    /** Quotes each argument for adbd's `sh -c`, the way `adb shell` callers must. */
    fun shellCommand(arguments: List<String>): String = arguments.joinToString(" ") { "'" + it.replace("'", "'\\''") + "'" }
}

class AdbMessage(val command: Int, val arg0: Int, val arg1: Int, val data: ByteArray)

/**
 * Splits a `shell,v2` stream into stdout, stderr and the exit code.
 * Packet: 1 byte id (1 stdout, 2 stderr, 3 exit) + 4 byte little-endian length + data.
 */
class ShellV2Decoder(private val limit: Int = 262_144) {
    private val pending = ByteArrayOutputStream()
    val stdout = ByteArrayOutputStream()
    val stderr = ByteArrayOutputStream()
    var exitCode: Int? = null; private set

    fun feed(bytes: ByteArray) {
        pending.write(bytes)
        val all = pending.toByteArray()
        var offset = 0
        while (all.size - offset >= 5) {
            val length = ByteBuffer.wrap(all, offset + 1, 4).order(ByteOrder.LITTLE_ENDIAN).int
            if (length < 0 || all.size - offset - 5 < length) break
            val start = offset + 5
            when (all[offset].toInt()) {
                1 -> if (stdout.size() < limit) stdout.write(all, start, minOf(length, limit - stdout.size()))
                2 -> if (stderr.size() < limit) stderr.write(all, start, minOf(length, limit - stderr.size()))
                3 -> if (length > 0) exitCode = all[start].toInt() and 0xff
            }
            offset = start + length
        }
        pending.reset()
        pending.write(all, offset, all.size - offset)
    }
}

class ShellResult(val exitCode: Int, val stdout: String, val stderr: String, val timedOut: Boolean)

/**
 * One adb transport over TLS to this phone's own adbd. Commands run one at a time; each opens a
 * `shell,v2,raw:` stream. Ported from Shizuku's AdbClient (Apache License 2.0), extended with
 * shell protocol v2 for exit codes and separate stderr.
 */
class AdbConnection(private val host: String, val port: Int, private val key: AdbKey) : Closeable {
    private val socket = Socket()
    private var tls: SSLSocket? = null
    private lateinit var input: DataInputStream
    private lateinit var output: OutputStream
    private var nextLocalId = 1
    @Volatile var closed = false; private set
    private val active: Socket get() = tls ?: socket
    var features: Set<String> = emptySet(); private set

    fun connect() {
        socket.connect(InetSocketAddress(host, port), 3_000)
        socket.tcpNoDelay = true
        socket.soTimeout = 10_000
        input = DataInputStream(socket.getInputStream()); output = socket.getOutputStream()
        write(AdbProtocol.A_CNXN, AdbProtocol.A_VERSION, AdbProtocol.MAX_DATA, "host::features=shell_v2,cmd\u0000".toByteArray())
        var message = read()
        if (message.command == AdbProtocol.A_STLS) {
            write(AdbProtocol.A_STLS, AdbProtocol.A_STLS_VERSION, 0)
            val secure = key.sslContext.socketFactory.createSocket(socket, host, port, true) as SSLSocket
            secure.startHandshake()
            tls = secure
            input = DataInputStream(secure.inputStream); output = secure.outputStream
            message = read()
        }
        // Wireless debugging always upgrades to TLS; an AUTH challenge means adbd does not know this key.
        if (message.command == AdbProtocol.A_AUTH) throw IOException("adbd asked for AUTH: this app is not paired")
        if (message.command != AdbProtocol.A_CNXN) throw IOException("unexpected adb reply ${message.command.toString(16)}")
        val banner = String(message.data).trimEnd('\u0000')
        features = banner.substringAfter("features=", "").substringBefore(';').split(',').filter { it.isNotBlank() }.toSet()
        active.soTimeout = 0
    }

    /** Runs [command] through `sh -c` as the shell user. Closes this connection on timeout. */
    fun shell(command: String, timeoutMs: Long): ShellResult {
        val deadline = System.currentTimeMillis() + timeoutMs
        val localId = nextLocalId++
        val decoder = ShellV2Decoder()
        write(AdbProtocol.A_OPEN, localId, 0, "shell,v2,raw:$command\u0000".toByteArray())
        var remoteId = 0
        try {
            while (true) {
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) throw SocketTimeoutException()
                active.soTimeout = remaining.toInt().coerceAtLeast(1)
                val message = read()
                if (message.arg1 != localId) continue // late traffic of an earlier stream
                when (message.command) {
                    AdbProtocol.A_OKAY -> remoteId = message.arg0
                    AdbProtocol.A_WRTE -> { remoteId = message.arg0; decoder.feed(message.data); write(AdbProtocol.A_OKAY, localId, remoteId) }
                    AdbProtocol.A_CLSE -> {
                        if (remoteId != 0) write(AdbProtocol.A_CLSE, localId, remoteId)
                        return ShellResult(decoder.exitCode ?: if (remoteId == 0) 127 else 255, decoder.stdout.toString(Charsets.UTF_8.name()).trimEnd(), decoder.stderr.toString(Charsets.UTF_8.name()).trimEnd(), false)
                    }
                }
            }
        } catch (e: SocketTimeoutException) {
            close()
            return ShellResult(124, decoder.stdout.toString(Charsets.UTF_8.name()).trimEnd(), decoder.stderr.toString(Charsets.UTF_8.name()).trimEnd(), true)
        } finally {
            if (!closed) runCatching { active.soTimeout = 0 }
        }
    }

    private fun write(command: Int, arg0: Int, arg1: Int, data: ByteArray = ByteArray(0)) {
        output.write(AdbProtocol.encode(command, arg0, arg1, data)); output.flush()
    }

    private fun read(): AdbMessage {
        val header = ByteArray(AdbProtocol.HEADER).also(input::readFully)
        val buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val command = buffer.int; val arg0 = buffer.int; val arg1 = buffer.int; val length = buffer.int
        buffer.int; val magic = buffer.int
        if (magic != command xor -1 || length < 0 || length > 1 shl 20) throw IOException("corrupt adb message")
        return AdbMessage(command, arg0, arg1, ByteArray(length).also(input::readFully))
    }

    override fun close() {
        closed = true
        runCatching { tls?.close() }
        runCatching { socket.close() }
    }
}
