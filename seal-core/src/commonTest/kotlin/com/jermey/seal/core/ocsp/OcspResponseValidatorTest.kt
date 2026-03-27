package com.jermey.seal.core.ocsp

import com.jermey.seal.core.asn1.Asn1Encoder
import com.jermey.seal.core.asn1.Asn1Tag
import com.jermey.seal.core.asn1.Oid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OcspResponseValidatorTest {

    // ── Helpers ─────────────────────────────────────────────────────

    /** OCSP Basic Response OID: 1.3.6.1.5.5.7.48.1.1 */
    private val basicResponseOid = Oid.fromDotNotation("1.3.6.1.5.5.7.48.1.1")
    /** OCSP Nonce OID: 1.3.6.1.5.5.7.48.1.2 */
    private val nonceOid = Oid.fromDotNotation("1.3.6.1.5.5.7.48.1.2")

    /**
     * Build a synthetic OCSP response DER.
     *
     * @param status Response status (0 = successful)
     * @param certStatusTag 0 = good, 1 = revoked, 2 = unknown
     * @param nonce Optional nonce to include in response extensions
     */
    private fun buildOcspResponse(
        status: Int = 0,
        certStatusTag: Int = 0,
        nonce: ByteArray? = null,
        includeResponseBytes: Boolean = true,
    ): ByteArray {
        val statusElement = Asn1Encoder.encodeEnumerated(status)

        if (status != 0 || !includeResponseBytes) {
            return Asn1Encoder.encodeSequence(statusElement)
        }

        // Build SingleResponse
        val singleResponse = buildSingleResponse(certStatusTag)

        // responderID — use byName [1] EXPLICIT
        val responderName = buildDummyName("OCSP Responder")
        val responderId = Asn1Encoder.encodeContextSpecific(1, true, responderName)

        // producedAt GeneralizedTime
        val producedAt = Asn1Encoder.encodeTlv(
            Asn1Tag.GENERALIZED_TIME, "20250601120000Z".encodeToByteArray()
        )

        // responses SEQUENCE OF SingleResponse
        val responsesSeq = Asn1Encoder.encodeSequence(singleResponse)

        // Build tbsResponseData
        val tbsElements = mutableListOf(responderId, producedAt, responsesSeq)

        // Optional nonce extension in responseExtensions [1]
        if (nonce != null) {
            val nonceExtension = Asn1Encoder.encodeSequence(
                Asn1Encoder.encodeOid(nonceOid),
                Asn1Encoder.encodeOctetString(Asn1Encoder.encodeOctetString(nonce)),
            )
            val extensionsSeq = Asn1Encoder.encodeSequence(nonceExtension)
            val extensionsWrapper = Asn1Encoder.encodeContextSpecific(1, true, extensionsSeq)
            tbsElements.add(extensionsWrapper)
        }

        val tbsResponseData = Asn1Encoder.encodeSequence(*tbsElements.toTypedArray())

        // signatureAlgorithm
        val sigAlg = Asn1Encoder.encodeSequence(
            Asn1Encoder.encodeOid(Oid.fromDotNotation("1.2.840.113549.1.1.11")),
            Asn1Encoder.encodeNull(),
        )

        // signature BIT STRING
        val signature = Asn1Encoder.encodeBitString(ByteArray(32))

        // BasicOCSPResponse
        val basicOcspResponse = Asn1Encoder.encodeSequence(tbsResponseData, sigAlg, signature)

        // responseBytes [0] EXPLICIT SEQUENCE { responseType OID, response OCTET STRING }
        val responseBytesSeq = Asn1Encoder.encodeSequence(
            Asn1Encoder.encodeOid(basicResponseOid),
            Asn1Encoder.encodeOctetString(basicOcspResponse),
        )
        val responseBytesWrapper = Asn1Encoder.encodeContextSpecific(0, true, responseBytesSeq)

        return Asn1Encoder.encodeSequence(statusElement, responseBytesWrapper)
    }

    private fun buildSingleResponse(certStatusTag: Int): ByteArray {
        // CertID (minimal)
        val certId = Asn1Encoder.encodeSequence(
            Asn1Encoder.encodeSequence(
                Asn1Encoder.encodeOid(Oid.fromDotNotation("1.3.14.3.2.26")),
                Asn1Encoder.encodeNull(),
            ),
            Asn1Encoder.encodeOctetString(ByteArray(20)),
            Asn1Encoder.encodeOctetString(ByteArray(20)),
            Asn1Encoder.encodeInteger(byteArrayOf(0x01)),
        )

        // certStatus: [0]=good, [1]=revoked, [2]=unknown
        val certStatus = when (certStatusTag) {
            0 -> Asn1Encoder.encodeContextSpecific(0, false, byteArrayOf())
            1 -> {
                // Revoked: [1] IMPLICIT SEQUENCE { GeneralizedTime, [0] EXPLICIT ENUMERATED }
                val revTime = Asn1Encoder.encodeTlv(
                    Asn1Tag.GENERALIZED_TIME, "20250301120000Z".encodeToByteArray()
                )
                Asn1Encoder.encodeContextSpecific(1, true, revTime)
            }
            2 -> Asn1Encoder.encodeContextSpecific(2, false, byteArrayOf())
            else -> Asn1Encoder.encodeContextSpecific(0, false, byteArrayOf())
        }

        // thisUpdate GeneralizedTime
        val thisUpdate = Asn1Encoder.encodeTlv(
            Asn1Tag.GENERALIZED_TIME, "20250601120000Z".encodeToByteArray()
        )

        // nextUpdate [0] EXPLICIT GeneralizedTime (optional)
        val nextUpdateValue = Asn1Encoder.encodeTlv(
            Asn1Tag.GENERALIZED_TIME, "20250602120000Z".encodeToByteArray()
        )
        val nextUpdate = Asn1Encoder.encodeContextSpecific(0, true, nextUpdateValue)

        return Asn1Encoder.encodeSequence(certId, certStatus, thisUpdate, nextUpdate)
    }

    private fun buildDummyName(cn: String): ByteArray {
        val cnOid = Asn1Encoder.encodeOid(Oid.fromDotNotation("2.5.4.3"))
        val cnValue = Asn1Encoder.encodeTlv(Asn1Tag.UTF8_STRING, cn.encodeToByteArray())
        val atv = Asn1Encoder.encodeSequence(cnOid, cnValue)
        val rdn = Asn1Encoder.encodeTlv(Asn1Tag.SET, atv)
        return Asn1Encoder.encodeSequence(rdn)
    }

    // ── Tests ──────────────────────────────────────────────────────

    @Test
    fun validateGoodResponseReturnsValid() {
        val responseBytes = buildOcspResponse(status = 0, certStatusTag = 0)
        val result = OcspResponseValidator.validate(responseBytes)
        assertIs<OcspValidationResult.Valid>(result)
        assertTrue(result.thisUpdate > 0)
    }

    @Test
    fun validateGoodResponseContainsOriginalBytes() {
        val responseBytes = buildOcspResponse(status = 0, certStatusTag = 0)
        val result = OcspResponseValidator.validate(responseBytes)
        assertIs<OcspValidationResult.Valid>(result)
        assertTrue(result.responseBytes.contentEquals(responseBytes))
    }

    @Test
    fun validateRevokedResponseReturnsRevoked() {
        val responseBytes = buildOcspResponse(status = 0, certStatusTag = 1)
        val result = OcspResponseValidator.validate(responseBytes)
        assertIs<OcspValidationResult.Revoked>(result)
        assertTrue(result.revocationTime > 0)
    }

    @Test
    fun validateUnknownStatusReturnsUnknown() {
        val responseBytes = buildOcspResponse(status = 0, certStatusTag = 2)
        val result = OcspResponseValidator.validate(responseBytes)
        assertIs<OcspValidationResult.Unknown>(result)
    }

    @Test
    fun validateErrorResponseStatusReturnsError() {
        // Status 1 = malformedRequest
        val responseBytes = buildOcspResponse(status = 1)
        val result = OcspResponseValidator.validate(responseBytes)
        assertIs<OcspValidationResult.Error>(result)
        assertTrue(result.reason.contains("malformedRequest"))
    }

    @Test
    fun validateInternalErrorStatusReturnsError() {
        // Status 2 = internalError
        val responseBytes = buildOcspResponse(status = 2)
        val result = OcspResponseValidator.validate(responseBytes)
        assertIs<OcspValidationResult.Error>(result)
        assertTrue(result.reason.contains("internalError"))
    }

    @Test
    fun validateTryLaterStatusReturnsError() {
        // Status 3 = tryLater
        val responseBytes = buildOcspResponse(status = 3)
        val result = OcspResponseValidator.validate(responseBytes)
        assertIs<OcspValidationResult.Error>(result)
        assertTrue(result.reason.contains("tryLater"))
    }

    @Test
    fun validateUnauthorizedStatusReturnsError() {
        // Status 6 = unauthorized
        val responseBytes = buildOcspResponse(status = 6)
        val result = OcspResponseValidator.validate(responseBytes)
        assertIs<OcspValidationResult.Error>(result)
        assertTrue(result.reason.contains("unauthorized"))
    }

    @Test
    fun validateMalformedResponseReturnsError() {
        val result = OcspResponseValidator.validate(byteArrayOf(0x00, 0x01, 0x02))
        assertIs<OcspValidationResult.Error>(result)
    }

    @Test
    fun validateEmptyResponseReturnsError() {
        val result = OcspResponseValidator.validate(byteArrayOf())
        assertIs<OcspValidationResult.Error>(result)
    }

    @Test
    fun validateWithMatchingNonceSucceeds() {
        val nonce = ByteArray(16) { it.toByte() }
        val responseBytes = buildOcspResponse(status = 0, certStatusTag = 0, nonce = nonce)
        val result = OcspResponseValidator.validate(responseBytes, expectedNonce = nonce)
        // Should still be Valid — nonce matching is lenient
        assertIs<OcspValidationResult.Valid>(result)
    }

    @Test
    fun validateWithMismatchedNonceStillSucceeds() {
        // Nonce validation is lenient — mismatch doesn't cause failure
        val responseNonce = ByteArray(16) { it.toByte() }
        val expectedNonce = ByteArray(16) { (it + 1).toByte() }
        val responseBytes = buildOcspResponse(status = 0, certStatusTag = 0, nonce = responseNonce)
        val result = OcspResponseValidator.validate(responseBytes, expectedNonce = expectedNonce)
        assertIs<OcspValidationResult.Valid>(result)
    }

    @Test
    fun validateWithExpectedNonceButNoNonceInResponseSucceeds() {
        // Response without nonce, expected nonce provided — should still succeed
        val expectedNonce = ByteArray(16) { it.toByte() }
        val responseBytes = buildOcspResponse(status = 0, certStatusTag = 0, nonce = null)
        val result = OcspResponseValidator.validate(responseBytes, expectedNonce = expectedNonce)
        assertIs<OcspValidationResult.Valid>(result)
    }

    @Test
    fun validateGoodResponseHasNextUpdate() {
        val responseBytes = buildOcspResponse(status = 0, certStatusTag = 0)
        val result = OcspResponseValidator.validate(responseBytes)
        assertIs<OcspValidationResult.Valid>(result)
        assertNotNull(result.nextUpdate)
        assertTrue(result.nextUpdate!! > 0)
    }

    @Test
    fun validateWithNullExpectedNonceSucceeds() {
        val responseBytes = buildOcspResponse(status = 0, certStatusTag = 0)
        val result = OcspResponseValidator.validate(responseBytes, expectedNonce = null)
        assertIs<OcspValidationResult.Valid>(result)
    }
}
