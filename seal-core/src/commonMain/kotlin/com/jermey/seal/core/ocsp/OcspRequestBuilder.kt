package com.jermey.seal.core.ocsp

import com.jermey.seal.core.asn1.Asn1Encoder
import com.jermey.seal.core.asn1.Asn1Parser
import com.jermey.seal.core.asn1.Asn1Tag
import com.jermey.seal.core.asn1.Oid
import kotlin.random.Random

/**
 * Result of building an OCSP request.
 */
internal data class OcspRequest(
    val requestBytes: ByteArray,
    val nonce: ByteArray?,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is OcspRequest) return false
        return requestBytes.contentEquals(other.requestBytes) &&
            (nonce?.contentEquals(other.nonce ?: byteArrayOf()) ?: (other.nonce == null))
    }

    override fun hashCode(): Int = requestBytes.contentHashCode()
}

/**
 * Builds DER-encoded OCSP requests per RFC 6960.
 */
internal object OcspRequestBuilder {
    /** SHA-1 AlgorithmIdentifier OID: 1.3.14.3.2.26 */
    private val SHA1_OID = Oid.fromDotNotation("1.3.14.3.2.26")

    /** OCSP nonce extension OID: 1.3.6.1.5.5.7.48.1.2 */
    private val NONCE_OID = Oid.fromDotNotation("1.3.6.1.5.5.7.48.1.2")

    fun buildRequest(
        leafCertDer: ByteArray,
        issuerCertDer: ByteArray,
        sha1Hash: (ByteArray) -> ByteArray,
        includeNonce: Boolean = true,
    ): OcspRequest {
        // 1. Parse leaf cert -> extract serialNumber
        val leafCert = Asn1Parser.parse(leafCertDer)
        val leafTbs = leafCert.childAt(0)
            ?: throw IllegalArgumentException("Invalid leaf certificate")
        val hasVersion = leafTbs.childAt(0)?.tag == Asn1Tag.contextSpecific(0, constructed = true)
        val serialNumberIndex = if (hasVersion) 1 else 0
        val serialNumberElement = leafTbs.childAt(serialNumberIndex)
            ?: throw IllegalArgumentException("Cannot find serial number in leaf certificate")
        val serialNumber = serialNumberElement.rawValue

        // 2. Parse issuer cert -> extract subject name (DER) and public key
        val issuerCert = Asn1Parser.parse(issuerCertDer)
        val issuerTbs = issuerCert.childAt(0)
            ?: throw IllegalArgumentException("Invalid issuer certificate")
        val issuerHasVersion =
            issuerTbs.childAt(0)?.tag == Asn1Tag.contextSpecific(0, constructed = true)
        val issuerSubjectIndex = if (issuerHasVersion) 5 else 4
        val issuerSubjectElement = issuerTbs.childAt(issuerSubjectIndex)
            ?: throw IllegalArgumentException("Cannot find issuer subject name")
        val issuerSubjectDer = issuerSubjectElement.fullEncoding

        // Get SPKI -> extract the public key bits (skip the AlgorithmIdentifier)
        val spkiIndex = if (issuerHasVersion) 6 else 5
        val spkiElement = issuerTbs.childAt(spkiIndex)
            ?: throw IllegalArgumentException("Cannot find issuer SPKI")
        val publicKeyBitString = spkiElement.childAt(1)
            ?: throw IllegalArgumentException("Cannot find public key in SPKI")
        // Skip the unused-bits byte for BIT STRING
        val publicKeyBytes = publicKeyBitString.rawValue.let {
            if (it.isNotEmpty()) it.copyOfRange(1, it.size) else it
        }

        // 3. Hash issuer name and public key with SHA-1
        val issuerNameHash = sha1Hash(issuerSubjectDer)
        val issuerKeyHash = sha1Hash(publicKeyBytes)

        // 4. Build CertID
        // AlgorithmIdentifier for SHA-1: SEQUENCE { OID sha1, NULL }
        val algorithmIdentifier = Asn1Encoder.encodeSequence(
            Asn1Encoder.encodeOid(SHA1_OID),
            Asn1Encoder.encodeNull(),
        )

        val certId = Asn1Encoder.encodeSequence(
            algorithmIdentifier,
            Asn1Encoder.encodeOctetString(issuerNameHash),
            Asn1Encoder.encodeOctetString(issuerKeyHash),
            Asn1Encoder.encodeInteger(serialNumber),
        )

        // 5. Build Request (wrapping CertID)
        val request = Asn1Encoder.encodeSequence(certId)

        // 6. Build requestList (SEQUENCE OF Request)
        val requestList = Asn1Encoder.encodeSequence(request)

        // 7. Build TBSRequest with optional nonce extension
        val nonce: ByteArray?
        val tbsRequest = if (includeNonce) {
            nonce = Random.nextBytes(16)
            val nonceExtension = Asn1Encoder.encodeSequence(
                Asn1Encoder.encodeOid(NONCE_OID),
                Asn1Encoder.encodeOctetString(Asn1Encoder.encodeOctetString(nonce)),
            )
            val extensions = Asn1Encoder.encodeSequence(nonceExtension)
            val extensionsWrapper = Asn1Encoder.encodeContextSpecific(2, true, extensions)
            Asn1Encoder.encodeSequence(requestList, extensionsWrapper)
        } else {
            nonce = null
            Asn1Encoder.encodeSequence(requestList)
        }

        // 8. Build OCSPRequest (wrapping TBSRequest)
        val ocspRequest = Asn1Encoder.encodeSequence(tbsRequest)

        return OcspRequest(requestBytes = ocspRequest, nonce = nonce)
    }
}
