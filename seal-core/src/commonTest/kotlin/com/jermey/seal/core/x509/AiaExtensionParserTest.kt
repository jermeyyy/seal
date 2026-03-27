package com.jermey.seal.core.x509

import com.jermey.seal.core.asn1.Asn1Encoder
import com.jermey.seal.core.asn1.Asn1Tag
import com.jermey.seal.core.asn1.Oid
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class AiaExtensionParserTest {

    // ── Helper: build a minimal DER certificate with given extensions ──

    /**
     * Build a minimal, structurally valid X.509 certificate (DER) with given extensions.
     * This is not a cryptographically valid certificate — just enough ASN.1 structure
     * for CertificateParser to parse it.
     */
    private fun buildMinimalCert(extensions: ByteArray? = null): ByteArray {
        // version [0] EXPLICIT INTEGER v3 (2)
        val version = Asn1Encoder.encodeContextSpecific(
            0, true, Asn1Encoder.encodeInteger(byteArrayOf(0x02))
        )
        // serialNumber INTEGER
        val serialNumber = Asn1Encoder.encodeInteger(byteArrayOf(0x01))
        // signature AlgorithmIdentifier = SEQUENCE { OID, NULL }
        val sigAlg = Asn1Encoder.encodeSequence(
            Asn1Encoder.encodeOid(Oid.fromDotNotation("1.2.840.113549.1.1.11")),
            Asn1Encoder.encodeNull(),
        )
        // issuer = SEQUENCE { SET { SEQUENCE { OID, UTF8String } } }
        val issuer = buildDummyName("Test Issuer")
        // validity = SEQUENCE { UTCTime, UTCTime }
        val validity = buildDummyValidity()
        // subject = SEQUENCE { SET { SEQUENCE { OID, UTF8String } } }
        val subject = buildDummyName("Test Subject")
        // subjectPublicKeyInfo
        val spki = buildDummySpki()

        val tbsElements = mutableListOf(
            version, serialNumber, sigAlg, issuer, validity, subject, spki
        )

        if (extensions != null) {
            // [3] EXPLICIT SEQUENCE OF Extension
            val extensionsSeq = Asn1Encoder.encodeSequence(extensions)
            val extensionsWrapper = Asn1Encoder.encodeContextSpecific(3, true, extensionsSeq)
            tbsElements.add(extensionsWrapper)
        }

        val tbs = Asn1Encoder.encodeSequence(*tbsElements.toTypedArray())
        // Complete certificate: SEQUENCE { TBS, signatureAlgorithm, signatureValue }
        return Asn1Encoder.encodeSequence(
            tbs,
            sigAlg,
            Asn1Encoder.encodeBitString(ByteArray(32)), // dummy signature
        )
    }

    private fun buildDummyName(cn: String): ByteArray {
        val cnOid = Asn1Encoder.encodeOid(Oid.fromDotNotation("2.5.4.3")) // commonName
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
            Asn1Encoder.encodeOid(Oid.fromDotNotation("1.2.840.113549.1.1.1")), // rsaEncryption
            Asn1Encoder.encodeNull(),
        )
        val publicKey = Asn1Encoder.encodeBitString(ByteArray(64))
        return Asn1Encoder.encodeSequence(algId, publicKey)
    }

    /**
     * Build an AIA extension with an OCSP responder URL.
     */
    private fun buildAiaExtension(ocspUrl: String): ByteArray {
        val aiaOid = Asn1Encoder.encodeOid(Oid.fromDotNotation("1.3.6.1.5.5.7.1.1"))
        val ocspMethodOid = Asn1Encoder.encodeOid(Oid.fromDotNotation("1.3.6.1.5.5.7.48.1"))
        // uniformResourceIdentifier [6] IA5String
        val uriElement = Asn1Encoder.encodeContextSpecific(6, false, ocspUrl.encodeToByteArray())
        val accessDescription = Asn1Encoder.encodeSequence(ocspMethodOid, uriElement)
        val aiaValue = Asn1Encoder.encodeSequence(accessDescription)
        // Extension: SEQUENCE { OID, OCTET STRING (wrapping the value) }
        return Asn1Encoder.encodeSequence(
            aiaOid,
            Asn1Encoder.encodeOctetString(aiaValue),
        )
    }

    // ── Tests ──────────────────────────────────────────────────────

    @Test
    fun extractOcspResponderUrlFromCertWithAia() {
        val ocspUrl = "http://ocsp.example.com"
        val aiaExt = buildAiaExtension(ocspUrl)
        val certDer = buildMinimalCert(extensions = aiaExt)

        val result = AiaExtensionParser.extractOcspResponderUrl(certDer)
        assertNotNull(result)
        assertEquals(ocspUrl, result)
    }

    @Test
    fun extractOcspResponderUrlReturnsNullWithoutAia() {
        val certDer = buildMinimalCert(extensions = null)
        val result = AiaExtensionParser.extractOcspResponderUrl(certDer)
        assertNull(result)
    }

    @Test
    fun extractOcspResponderUrlReturnsNullForInvalidDer() {
        val result = AiaExtensionParser.extractOcspResponderUrl(byteArrayOf(0x00, 0x01, 0x02))
        assertNull(result)
    }

    @Test
    fun extractOcspResponderUrlReturnsNullForEmptyBytes() {
        val result = AiaExtensionParser.extractOcspResponderUrl(byteArrayOf())
        assertNull(result)
    }

    @Test
    fun extractOcspResponderUrlWithNonOcspAiaReturnsNull() {
        // Build AIA with CA Issuers method (1.3.6.1.5.5.7.48.2), not OCSP
        val aiaOid = Asn1Encoder.encodeOid(Oid.fromDotNotation("1.3.6.1.5.5.7.1.1"))
        val caIssuersOid = Asn1Encoder.encodeOid(Oid.fromDotNotation("1.3.6.1.5.5.7.48.2"))
        val uriElement = Asn1Encoder.encodeContextSpecific(
            6, false, "http://ca.example.com/issuer.crt".encodeToByteArray()
        )
        val accessDescription = Asn1Encoder.encodeSequence(caIssuersOid, uriElement)
        val aiaValue = Asn1Encoder.encodeSequence(accessDescription)
        val aiaExt = Asn1Encoder.encodeSequence(
            aiaOid,
            Asn1Encoder.encodeOctetString(aiaValue),
        )

        val certDer = buildMinimalCert(extensions = aiaExt)
        val result = AiaExtensionParser.extractOcspResponderUrl(certDer)
        assertNull(result)
    }

    @Test
    fun aiaOidConstant() {
        assertEquals("1.3.6.1.5.5.7.1.1", AiaExtensionParser.AIA_OID.dotNotation)
    }

    @Test
    fun ocspMethodOidConstant() {
        assertEquals("1.3.6.1.5.5.7.48.1", AiaExtensionParser.OCSP_METHOD_OID.dotNotation)
    }
}
