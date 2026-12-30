package com.jermey.seal.core.pinning

import com.jermey.seal.core.crypto.createCryptoVerifier
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Checks signatures made with OpenSSL, because the shared tests use fake crypto. */
class IosPinSignatureTest {
    private val payload = """{"format":1}""".encodeToByteArray()

    private fun assertVerifies(publicKey: String, signature: String) {
        val verifier = PinSignatureVerifier(listOf(SigningKey.parse(publicKey)), createCryptoVerifier())
        val signatureBytes = Base64.decode(signature)
        assertTrue(verifier.isValid(SignedPins(payload, signatureBytes)))
        assertFalse(verifier.isValid(SignedPins(payload + 32, signatureBytes)), "changed payload")
    }

    @Test
    fun verifiesEcSignatures() = assertVerifies(
        publicKey =
            "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEy7E0+YEoGslO6ioucG3ysClSX/F6h5mEVkHgpXvKmSB4plpAorKE8mBEQkIQmADh" +
            "eAmTCi6I+Hhp6jJ4NZF8gg==",
        signature =
            "MEUCIQDP0NF2KCqpYZX1ZQ+C4zU8Bc0L9NBQajRRxq4r3X1sTgIgLT+lWIkB7uOhG3F2ZHs82Khxo4vbPj2gjgqZzJ+a3w0=",
    )

    @Test
    fun verifiesRsaSignatures() = assertVerifies(
        publicKey =
            "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAtRZBTSjbrCWgNnDR4t2nfvRN1QwWhPoeBYb20lwPqhU1hgTXrx+Ml7Js" +
            "itQPsA2fit2dtnKQm05l02nzxvrRMqwkIOMdBtj+R7p26HaUPXn6H+18sf5enzmoLqhlZWEnYtaA/z+D5irmcsugdB0QZiWLRbxO" +
            "RpSL59WjbfmFTXasYwW85IIPOHLs458UpRvGZbaY3BQ+zQmEP2D2MSjzEvdm0EWFridZdk/Bcsi17M2L6LNxknJgXN1W5PqGz7WZ" +
            "fNXL4RtXnkWGfQP5/DsTjNY/d6QligXwWlACov2hYi2j1xvZhPtamC+vDPD9xkLZjbKzEaWNkB0C6FDDQ3WvQQIDAQAB",
        signature =
            "Hcv/LFOCKuXzdcTWYvGqcN4f1h6LtlR5l3CvxT0BK8kIxa/l7V8HEPeW9Y1GCvI/ai58AABK4h7fgyKVGzpW3g0vdrWic0kI5SG5" +
            "xuHqmAIp3ZKSZ+zHH/S/MCqAQXoeXGjGX3FfQxcBDvPaY+RdVpWDD7ihD0+hvo88rtkLVrp7UBltUc/zySleK9HINSpn1jzUet5+" +
            "53qBqmDQiS2QWDXFYQC63lsPErWdsBTYe2EEgcXOqZEd5SZA3GW+N0SIVyZkE1NwrsDHBgzqSfjrtFF+DgS78BJrzrrRGN418VbR" +
            "8QxWxT2GBp8IYttBz5SP+39hQpWEv9+x5oVrPe1VwA==",
    )
}
