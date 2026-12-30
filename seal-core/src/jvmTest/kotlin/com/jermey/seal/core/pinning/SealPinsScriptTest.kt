package com.jermey.seal.core.pinning

import com.jermey.seal.core.crypto.createCryptoVerifier
import okhttp3.CertificatePinner
import okhttp3.tls.HeldCertificate
import org.junit.Assume.assumeTrue
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Checks that Seal accepts what `scripts/seal-pins.sh` makes. */
class SealPinsScriptTest {
    private val script = File("../scripts/seal-pins.sh").absoluteFile
    private val dir = Files.createTempDirectory("seal pins").toFile()

    @BeforeTest
    fun requireOpenSsl() {
        assumeTrue("needs openssl and sh", runCatching { ProcessBuilder("openssl", "version").start().waitFor() }.getOrNull() == 0)
    }

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private class Output(val exitCode: Int, val text: String)

    private fun run(vararg arguments: String): Output {
        val process = ProcessBuilder("sh", script.path, *arguments).directory(dir).start()
        val text = process.inputStream.bufferedReader().readText()
        return Output(process.waitFor(), text)
    }

    @Test
    fun signsAFileThatSealAccepts() {
        val publicKey = run("keygen", "signing key.pem").text.trim()
        File(dir, "pins.json").writeBytes(pinFilePayload(sequence = 7))

        val signed = SignedPins.fromFile(run("sign", "pins.json", "signing key.pem").text.encodeToByteArray())

        assertContentEquals(pinFilePayload(sequence = 7), signed.payload)
        assertEquals(7, PinFile.parsePayload(signed.payload).sequence)
        assertTrue(PinSignatureVerifier(listOf(SigningKey.parse(publicKey)), createCryptoVerifier()).isValid(signed))
    }

    @Test
    fun keygenNeverOverwritesAKey() {
        run("keygen", "key.pem")
        val key = File(dir, "key.pem").readText()
        assertNotEquals(0, run("keygen", "key.pem").exitCode)
        assertEquals(key, File(dir, "key.pem").readText())
    }

    @Test
    fun printsTheSamePinForACertificateAndItsKeys() {
        val held = HeldCertificate.Builder().build()
        File(dir, "cert.pem").writeText(held.certificatePem())
        File(dir, "key.pem").writeText(held.privateKeyPkcs8Pem())
        val expected = CertificatePinner.pin(held.certificate)
        assertEquals(expected, run("pin", "cert.pem").text.trim())
        assertEquals(expected, run("pin", "key.pem").text.trim())
    }

    @Test
    fun failsWithoutOutputForUnusableInput() {
        File(dir, "junk.pem").writeText("junk")
        File(dir, "pins.json").writeBytes(pinFilePayload())
        for (arguments in listOf(arrayOf("pin", "junk.pem"), arrayOf("sign", "pins.json", "junk.pem"), arrayOf("sign", "missing", "junk.pem"))) {
            val output = run(*arguments)
            assertNotEquals(0, output.exitCode)
            assertEquals("", output.text)
        }
    }
}
