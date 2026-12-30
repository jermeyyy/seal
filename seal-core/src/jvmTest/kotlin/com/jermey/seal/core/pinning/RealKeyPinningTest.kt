package com.jermey.seal.core.pinning

import com.jermey.seal.core.crypto.createCryptoVerifier
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Uses real keys and files, unlike the shared tests. */
class RealKeyPinningTest {
    private val ec = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    private val rsa = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val payload = pinFilePayload()

    private fun sign(algorithm: String, key: KeyPair) = SignedPins(
        payload,
        Signature.getInstance(algorithm).run { initSign(key.private); update(payload); sign() },
    )

    private fun verifier(vararg keys: KeyPair) =
        PinSignatureVerifier(keys.map { SigningKey.parse(Base64.encode(it.public.encoded)) }, createCryptoVerifier())

    @Test
    fun verifiesEcAndRsaSignatures() {
        assertTrue(verifier(ec).isValid(sign("SHA256withECDSA", ec)))
        assertTrue(verifier(rsa).isValid(sign("SHA256withRSA", rsa)))
        assertTrue(verifier(ec, rsa).isValid(sign("SHA256withRSA", rsa)), "backup key")
        assertFalse(verifier(ec).isValid(sign("SHA256withRSA", rsa)))
    }

    @Test
    fun rejectsChangedPayload() {
        val signed = sign("SHA256withECDSA", ec)
        assertFalse(verifier(ec).isValid(SignedPins(payload + 32, signed.signature)))
    }

    @Test
    fun diskStoreSurvivesANewInstance() = runBlocking {
        val dir = Files.createTempDirectory("seal-pins").toFile()
        try {
            assertNull(DiskPinStore(dir).read())
            DiskPinStore(dir).write(byteArrayOf(1, 2, 3))
            DiskPinStore(dir).write(byteArrayOf(4, 5))
            assertContentEquals(byteArrayOf(4, 5), DiskPinStore(dir).read())
            assertEquals(1, dir.walk().count { it.isFile }, "no temporary files left behind")
        } finally {
            dir.deleteRecursively()
        }
    }
}
