package com.jermey.seal.core.pinning

import com.jermey.seal.core.asn1.Asn1ParseException
import com.jermey.seal.core.asn1.Asn1Parser
import com.jermey.seal.core.asn1.Asn1Tag
import com.jermey.seal.core.asn1.Oid
import com.jermey.seal.core.crypto.CryptoVerifier
import com.jermey.seal.core.model.SignatureAlgorithm
import kotlin.io.encoding.Base64

/** A public key that may sign pins. */
internal class SigningKey private constructor(
    val spki: ByteArray,
    val algorithm: SignatureAlgorithm,
) {
    companion object {
        private val EC = Oid.fromDotNotation("1.2.840.10045.2.1")
        private val RSA = Oid.fromDotNotation("1.2.840.113549.1.1.1")

        /** Reads a public key given as PEM, or as the Base64 text inside a PEM file. */
        fun parse(text: String): SigningKey {
            val base64 = text.lineSequence().filterNot { it.startsWith("-----") }.joinToString("").filterNot { it.isWhitespace() }
            try {
                val spki = Base64.decode(base64)
                val algorithmId = Asn1Parser.parse(spki).childAt(0)
                val oid = algorithmId?.childAt(0)?.takeIf { it.tag == Asn1Tag.OID }
                    ?: throw IllegalArgumentException("not a public key")
                val algorithm = when (Oid.fromDer(oid.rawValue)) {
                    EC -> SignatureAlgorithm.ECDSA
                    RSA -> SignatureAlgorithm.RSA
                    else -> throw IllegalArgumentException("only EC and RSA keys are supported")
                }
                return SigningKey(spki, algorithm)
            } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("Unusable signing key: ${e.message}", e)
            } catch (e: Asn1ParseException) {
                throw IllegalArgumentException("Unusable signing key: ${e.message}", e)
            }
        }
    }
}

/** Accepts a signature made by any of [keys]. */
internal class PinSignatureVerifier(
    private val keys: List<SigningKey>,
    private val crypto: CryptoVerifier,
) {
    fun isValid(signed: SignedPins): Boolean =
        keys.any { crypto.verifySignature(it.spki, signed.payload, signed.signature, it.algorithm) }
}
