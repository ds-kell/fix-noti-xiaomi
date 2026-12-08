package io.github.hypernotifyfix

import io.github.hypernotifyfix.core.adb.AdbCertificate
import io.github.hypernotifyfix.core.adb.AdbProtocol
import io.github.hypernotifyfix.core.adb.AdbPublicKey
import io.github.hypernotifyfix.core.adb.ShellV2Decoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyPairGenerator
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.Base64

class AdbProtocolTest {
    private fun packet(id: Int, data: ByteArray) = ByteBuffer.allocate(5 + data.size).order(ByteOrder.LITTLE_ENDIAN).put(id.toByte()).putInt(data.size).put(data).array()

    @Test fun shellQuotingSurvivesQuotesAndSpaces() {
        assertEquals("'settings' 'put' 'global' 'a b'", AdbProtocol.shellCommand(listOf("settings", "put", "global", "a b")))
        assertEquals("'sh' '-c' 'echo '\\''hi'\\'''", AdbProtocol.shellCommand(listOf("sh", "-c", "echo 'hi'")))
    }

    @Test fun shellV2SplitsStreamsAcrossChunks() {
        val stream = packet(1, "out\n".toByteArray()) + packet(2, "err".toByteArray()) + packet(1, "more".toByteArray()) + packet(3, byteArrayOf(3))
        val decoder = ShellV2Decoder()
        stream.toList().chunked(3).forEach { decoder.feed(it.toByteArray()) }
        assertEquals("out\nmore", decoder.stdout.toString())
        assertEquals("err", decoder.stderr.toString())
        assertEquals(3, decoder.exitCode)
    }

    @Test fun messageHeaderMatchesAdbFormat() {
        val bytes = AdbProtocol.encode(AdbProtocol.A_OPEN, 1, 0, "ab".toByteArray())
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(AdbProtocol.A_OPEN, buffer.int); assertEquals(1, buffer.int); assertEquals(0, buffer.int)
        assertEquals(2, buffer.int); assertEquals('a'.code + 'b'.code, buffer.int); assertEquals(AdbProtocol.A_OPEN xor -1, buffer.int)
        assertEquals(26, bytes.size)
    }

    @Test fun selfSignedCertificateParsesAndVerifies() {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val der = AdbCertificate.selfSigned(pair.public as RSAPublicKey, pair.private)
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
        cert.verify(pair.public)
        assertEquals("CN=00", cert.subjectX500Principal.name)
        assertEquals(3, cert.version)
    }

    @Test fun adbPublicKeyHasAndroidStructSize() {
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val encoded = String(AdbPublicKey.encode(pair.public as RSAPublicKey, "HyperOS Toolkit"))
        assertTrue(encoded.endsWith(" HyperOS Toolkit\u0000"))
        assertEquals(524, Base64.getDecoder().decode(encoded.substringBefore(' ')).size)
    }
}
