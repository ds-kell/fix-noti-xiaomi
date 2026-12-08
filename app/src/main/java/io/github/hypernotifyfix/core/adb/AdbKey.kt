package io.github.hypernotifyfix.core.adb

import android.annotation.SuppressLint
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.Key
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPrivateCrtKey
import java.security.interfaces.RSAPrivateKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAKeyGenParameterSpec
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509ExtendedTrustManager

/**
 * The RSA key this app pairs with adbd, plus the TLS context that presents it.
 * Ported from Shizuku's AdbKey (Apache License 2.0). The private key is stored AES-GCM encrypted
 * with an AndroidKeyStore key (software key fallback), like Shizuku. The self-signed certificate is
 * built with [AdbCertificate] instead of BouncyCastle to keep the APK small.
 */
class AdbKey(context: Context, private val name: String = "HyperOS Toolkit") {
    private val prefs = context.applicationContext.getSharedPreferences("adb_key", Context.MODE_PRIVATE)
    private val encryptionKey: Key = runCatching { keyStoreKey() }.getOrElse { softwareKey() }
    private val privateKey: RSAPrivateKey = loadOrCreatePrivateKey()
    private val publicKey: RSAPublicKey = KeyFactory.getInstance("RSA").generatePublic(
        RSAPublicKeySpec(privateKey.modulus, (privateKey as? RSAPrivateCrtKey)?.publicExponent ?: RSAKeyGenParameterSpec.F4)
    ) as RSAPublicKey
    private val certificate: X509Certificate = CertificateFactory.getInstance("X.509")
        .generateCertificate(ByteArrayInputStream(AdbCertificate.selfSigned(publicKey, privateKey))) as X509Certificate

    /** Android adb public key format ("<base64> name\0"), what adbd stores for a paired host. */
    val adbPublicKey: ByteArray by lazy { AdbPublicKey.encode(publicKey, name) }

    val sslContext: SSLContext by lazy {
        SSLContext.getInstance("TLSv1.3").apply { init(arrayOf(keyManager), arrayOf(trustAll), SecureRandom()) }
    }

    private fun keyStoreKey(): Key {
        if (prefs.getString(PREF_MODE, null) == MODE_SOFTWARE) return softwareKey()
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        keyStore.getKey(ALIAS, null)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
            .also { prefs.edit().putString(PREF_MODE, MODE_KEYSTORE).apply() }
    }

    private fun softwareKey(): Key {
        prefs.edit().putString(PREF_MODE, MODE_SOFTWARE).apply()
        prefs.getString(PREF_SOFTWARE_KEY, null)?.let { return SecretKeySpec(Base64.getDecoder().decode(it), "AES") }
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        prefs.edit().putString(PREF_SOFTWARE_KEY, Base64.getEncoder().encodeToString(bytes)).apply()
        return SecretKeySpec(bytes, "AES")
    }

    private fun loadOrCreatePrivateKey(): RSAPrivateKey {
        val aad = "adbkey".toByteArray().copyOf(16)
        prefs.getString(PREF_KEY, null)?.let { stored ->
            runCatching {
                val data = Base64.getDecoder().decode(stored)
                val cipher = Cipher.getInstance(GCM)
                cipher.init(Cipher.DECRYPT_MODE, encryptionKey, GCMParameterSpec(128, data, 0, 12))
                cipher.updateAAD(aad)
                val plain = cipher.doFinal(data, 12, data.size - 12)
                return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(plain)) as RSAPrivateKey
            }
        }
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(RSAKeyGenParameterSpec(2048, RSAKeyGenParameterSpec.F4)) }.generateKeyPair()
        val cipher = Cipher.getInstance(GCM)
        cipher.init(Cipher.ENCRYPT_MODE, encryptionKey)
        cipher.updateAAD(aad)
        val sealed = cipher.iv + cipher.doFinal(pair.private.encoded)
        prefs.edit().putString(PREF_KEY, Base64.getEncoder().encodeToString(sealed)).apply()
        return pair.private as RSAPrivateKey
    }

    private val keyManager = object : X509ExtendedKeyManager() {
        override fun chooseClientAlias(keyTypes: Array<out String>, issuers: Array<out Principal>?, socket: Socket?) = if ("RSA" in keyTypes) ALIAS else null
        override fun getCertificateChain(alias: String?) = if (alias == ALIAS) arrayOf(certificate) else null
        override fun getPrivateKey(alias: String?): PrivateKey? = if (alias == ALIAS) privateKey else null
        override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null
        override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null
        override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null
    }

    // adbd presents a self-signed certificate; trust comes from the pairing code (SPAKE2), not a CA.
    @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager")
    private val trustAll = object : X509ExtendedTrustManager() {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) {}
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) {}
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) {}
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) {}
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    companion object {
        private const val ALIAS = "hyperos_toolkit_adbkey"
        private const val GCM = "AES/GCM/NoPadding"
        private const val PREF_KEY = "adbkey"
        private const val PREF_MODE = "adbkey_encryption_mode"
        private const val PREF_SOFTWARE_KEY = "adbkey_software_key"
        private const val MODE_KEYSTORE = "keystore"
        private const val MODE_SOFTWARE = "software"
    }
}

/** adb's RSAPublicKey struct (android_pubkey.cpp), base64 encoded, followed by " name\0". */
object AdbPublicKey {
    private const val MODULUS_BYTES = 256
    private const val WORDS = MODULUS_BYTES / 4

    fun encode(key: RSAPublicKey, name: String): ByteArray {
        val r32 = BigInteger.ONE.shiftLeft(32)
        val n0inv = key.modulus.mod(r32).modInverse(r32).negate()
        val rr = BigInteger.ONE.shiftLeft(MODULUS_BYTES * 8).modPow(BigInteger.valueOf(2), key.modulus)
        val buffer = ByteBuffer.allocate(8 + 2 * MODULUS_BYTES + 4).order(ByteOrder.LITTLE_ENDIAN)
        buffer.putInt(WORDS)
        buffer.putInt(n0inv.toInt())
        words(key.modulus).forEach(buffer::putInt)
        words(rr).forEach(buffer::putInt)
        buffer.putInt(key.publicExponent.toInt())
        return Base64.getEncoder().encode(buffer.array()) + " $name\u0000".toByteArray()
    }

    private fun words(value: BigInteger): IntArray {
        val mask = BigInteger.valueOf(0xFFFFFFFFL)
        return IntArray(WORDS) { i -> value.shiftRight(32 * i).and(mask).toLong().toInt() }
    }
}

/** Minimal DER encoder for a self-signed X.509 v3 certificate (CN=00), enough for adbd's TLS. */
object AdbCertificate {
    private val SHA256_WITH_RSA = der(0x30, der(0x06, byteArrayOf(0x2a, 0x86.toByte(), 0x48, 0x86.toByte(), 0xf7.toByte(), 0x0d, 0x01, 0x01, 0x0b)), byteArrayOf(0x05, 0x00))
    private val NAME = der(0x30, der(0x31, der(0x30, der(0x06, byteArrayOf(0x55, 0x04, 0x03)), der(0x0c, "00".toByteArray()))))

    fun selfSigned(publicKey: RSAPublicKey, privateKey: PrivateKey): ByteArray {
        val validity = der(0x30, der(0x17, "700101000000Z".toByteArray()), der(0x17, "480101000000Z".toByteArray()))
        val tbs = der(0x30, der(0xa0, der(0x02, byteArrayOf(2))), der(0x02, byteArrayOf(1)), SHA256_WITH_RSA, NAME, validity, NAME, publicKey.encoded)
        val signature = Signature.getInstance("SHA256withRSA").apply { initSign(privateKey); update(tbs) }.sign()
        return der(0x30, tbs, SHA256_WITH_RSA, der(0x03, byteArrayOf(0) + signature))
    }

    fun der(tag: Int, vararg parts: ByteArray): ByteArray {
        val body = ByteArrayOutputStream().apply { parts.forEach { write(it) } }.toByteArray()
        val out = ByteArrayOutputStream()
        out.write(tag)
        when {
            body.size < 0x80 -> out.write(body.size)
            body.size < 0x100 -> { out.write(0x81); out.write(body.size) }
            body.size < 0x10000 -> { out.write(0x82); out.write(body.size shr 8); out.write(body.size and 0xff) }
            else -> { out.write(0x83); out.write(body.size shr 16); out.write((body.size shr 8) and 0xff); out.write(body.size and 0xff) }
        }
        out.write(body)
        return out.toByteArray()
    }
}
