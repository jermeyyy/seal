package com.jermey.seal.core.ocsp

import com.jermey.seal.core.asn1.Asn1Encoder
import com.jermey.seal.core.asn1.Asn1Parser
import com.jermey.seal.core.asn1.Asn1Tag
import com.jermey.seal.core.asn1.Oid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OcspRequestBuilderTest {

    // ── Helpers ─────────────────────────────────────────────────────

    /** Dummy SHA-1 hash: returns the first 20 bytes (zero-padded if shorter). */
    private val dummySha1: (ByteArray) -> ByteArray = { input ->
        ByteArray(20).also { result ->
            input.copyInto(result, endIndex = minOf(input.size, 20))
        }
    }

    /** Build a minimal DER-encoded certificate for testing. */
    private fun buildMinimalCert(
        serialNumber: ByteArray = byteArrayOf(0x01),
        subjectCn: String = "Test",
    ): ByteArray {
        val version = Asn1Encoder.encodeContextSpecific(
            0, true, Asn1Encoder.encodeInteger(byteArrayOf(0x02))
        )
        val serial = Asn1Encoder.encodeInteger(serialNumber)
        val sigAlg = Asn1Encoder.encodeSequence(
            Asn1Encoder.encodeOid(Oid.fromDotNotation("1.2.840.113549.1.1.11")),
            Asn1Encoder.encodeNull(),
        )
        val name = buildDummyName(subjectCn)
        val validity = buildDummyValidity()
        val spki = buildDummySpki()

        val tbs = Asn1Encoder.encodeSequence(
            version, serial, sigAlg, name, validity, name, spki,
        )
        return Asn1Encoder.encodeSequence(
            tbs, sigAlg, Asn1Encoder.encodeBitString(ByteArray(32)),
        )
    }

    private fun buildDummyName(cn: String): ByteArray {
        val cnOid = Asn1Encoder.encodeOid(Oid.fromDotNotation("2.5.4.3"))
        val cnValue = Asn1Encoder.encodeTlv(Asn1Tag.UTF8_STRING, cn.encodeToByteArray())
        val atv = Asn1Encoder.encodeSequence(cnOid, cnValue)
        val rdn = Asn1Encoder.encodeTlv(Asn1Tag.SET, atv)
        return Asn1Encoder.encodeSequence(rdn)
    }

    private fun buildDummyValidity(): ByteArray {
        val notBefore = Asn1Encoder.encodeTlv(Asn1Tag.UTC_TIME, "250101000000Z".encodeToByteArray())
        val notAfter = Asn1Encoder.encodeTlv(Asn1Tag.UTC_TIME, "261231235959Z".encodeToByteArray())
        return Asn1Encoder.encodeSequence(notBefore, notAfter)
    }

    private fun buildDummySpki(): ByteArray {
        val algId = Asn1Encoder.encodeSequence(
            Asn1Encoder.encodeOid(Oid.fromDotNotation("1.2.840.113549.1.1.1")),
            Asn1Encoder.encodeNull(),
        )
        return Asn1Encoder.encodeSequence(algId, Asn1Encoder.encodeBitString(ByteArray(64)))
    }

    // ── Tests ──────────────────────────────────────────────────────

    @Test
    fun buildRequestProducesParseableDer() {
        val leaf = buildMinimalCert(serialNumber = byteArrayOf(0x42))
        val issuer = buildMinimalCert(subjectCn = "Issuer CA")

        val result = OcspRequestBuilder.buildRequest(leaf, issuer, dummySha1, includeNonce = false)
        val parsed = Asn1Parser.parse(result.requestBytes)

        // OCSPRequest is a SEQUENCE
        assertEquals(Asn1Tag.SEQUENCE, parsed.tag)
    }

    @Test
    fun buildRequestWithNonceIncludesNonce() {
        val leaf = buildMinimalCert()
        val issuer = buildMinimalCert(subjectCn = "Issuer CA")

        val result = OcspRequestBuilder.buildRequest(leaf, issuer, dummySha1, includeNonce = true)

        assertNotNull(result.nonce)
        assertEquals(16, result.nonce!!.size)
    }

    @Test
    fun buildRequestWithoutNonceHasNullNonce() {
        val leaf = buildMinimalCert()
        val issuer = buildMinimalCert(subjectCn = "Issuer CA")

        val result = OcspRequestBuilder.buildRequest(leaf, issuer, dummySha1, includeNonce = false)

        assertNull(result.nonce)
    }

    @Test
    fun buildRequestContainsCertIdStructure() {
        val leaf = buildMinimalCert(serialNumber = byteArrayOf(0x42))
        val issuer = buildMinimalCert(subjectCn = "Issuer CA")

        val result = OcspRequestBuilder.buildRequest(leaf, issuer, dummySha1, includeNonce = false)
        val parsed = Asn1Parser.parse(result.requestBytes)

        // OCSPRequest → SEQUENCE → tbsRequest (SEQUENCE) → requestList (SEQUENCE) →
        //   Request (SEQUENCE) → CertID (SEQUENCE)
        val tbsRequest = parsed.childAt(0)
        assertNotNull(tbsRequest)
        assertEquals(Asn1Tag.SEQUENCE, tbsRequest.tag)

        val requestList = tbsRequest.childAt(0)
        assertNotNull(requestList)
        assertEquals(Asn1Tag.SEQUENCE, requestList.tag)

        val request = requestList.childAt(0)
        assertNotNull(request)
        assertEquals(Asn1Tag.SEQUENCE, request.tag)

        val certId = request.childAt(0)
        assertNotNull(certId)
        assertEquals(Asn1Tag.SEQUENCE, certId.tag)

        // CertID: AlgorithmIdentifier, issuerNameHash, issuerKeyHash, serialNumber
        assertEquals(4, certId.children.size)
        assertEquals(Asn1Tag.SEQUENCE, certId.childAt(0)!!.tag)     // AlgorithmIdentifier
        assertEquals(Asn1Tag.OCTET_STRING, certId.childAt(1)!!.tag) // issuerNameHash
        assertEquals(Asn1Tag.OCTET_STRING, certId.childAt(2)!!.tag) // issuerKeyHash
        assertEquals(Asn1Tag.INTEGER, certId.childAt(3)!!.tag)      // serialNumber
    }

    @Test
    fun buildRequestWithNonceContainsExtensionWrapper() {
        val leaf = buildMinimalCert()
        val issuer = buildMinimalCert(subjectCn = "Issuer CA")

        val result = OcspRequestBuilder.buildRequest(leaf, issuer, dummySha1, includeNonce = true)
        val parsed = Asn1Parser.parse(result.requestBytes)

        // tbsRequest should have requestList and [2] extensions wrapper
        val tbsRequest = parsed.childAt(0)!!
        assertTrue(tbsRequest.children.size >= 2)

        // The extensions wrapper is context-specific [2] constructed
        val extensionsWrapper = tbsRequest.findChild(Asn1Tag.contextSpecific(2, constructed = true))
        assertNotNull(extensionsWrapper)
    }

    @Test
    fun buildRequestHashesAre20Bytes() {
        val leaf = buildMinimalCert(serialNumber = byteArrayOf(0x42))
        val issuer = buildMinimalCert(subjectCn = "Issuer CA")

        val result = OcspRequestBuilder.buildRequest(leaf, issuer, dummySha1, includeNonce = false)
        val parsed = Asn1Parser.parse(result.requestBytes)

        // Navigate to CertID
        val certId = parsed.childAt(0)!!.childAt(0)!!.childAt(0)!!.childAt(0)!!

        // issuerNameHash should be 20 bytes
        assertEquals(20, certId.childAt(1)!!.rawValue.size)
        // issuerKeyHash should be 20 bytes
        assertEquals(20, certId.childAt(2)!!.rawValue.size)
    }

    @Test
    fun buildRequestSerialNumberMatchesLeafCert() {
        val serialBytes = byteArrayOf(0x42, 0xFF.toByte())
        val leaf = buildMinimalCert(serialNumber = serialBytes)
        val issuer = buildMinimalCert(subjectCn = "Issuer CA")

        val result = OcspRequestBuilder.buildRequest(leaf, issuer, dummySha1, includeNonce = false)
        val parsed = Asn1Parser.parse(result.requestBytes)

        // Navigate to CertID → serialNumber
        val certId = parsed.childAt(0)!!.childAt(0)!!.childAt(0)!!.childAt(0)!!
        val serialElement = certId.childAt(3)!!
        // The raw value may have a leading zero for positive integers, so strip it
        val rawSerial = serialElement.rawValue
        val effectiveSerial = if (rawSerial.size > serialBytes.size && rawSerial[0] == 0.toByte()) {
            rawSerial.copyOfRange(1, rawSerial.size)
        } else {
            rawSerial
        }
        assertTrue(effectiveSerial.contentEquals(serialBytes))
    }
}
