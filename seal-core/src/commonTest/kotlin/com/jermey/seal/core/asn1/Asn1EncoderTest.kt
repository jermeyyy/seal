package com.jermey.seal.core.asn1

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class Asn1EncoderTest {

    // ── Helper ──────────────────────────────────────────────────────

    private fun hex(s: String): ByteArray =
        s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    // ── encodeNull ─────────────────────────────────────────────────

    @Test
    fun encodeNullProducesCorrectDer() {
        val encoded = Asn1Encoder.encodeNull()
        assertEquals(2, encoded.size)
        assertEquals(0x05, encoded[0].toInt() and 0xFF)
        assertEquals(0x00, encoded[1].toInt() and 0xFF)
    }

    // ── encodeInteger ──────────────────────────────────────────────

    @Test
    fun encodeSmallInteger() {
        val encoded = Asn1Encoder.encodeInteger(byteArrayOf(0x05))
        val parsed = Asn1Parser.parse(encoded)
        assertEquals(Asn1Tag.INTEGER, parsed.tag)
        assertEquals(0x05, parsed.rawValue[0].toInt() and 0xFF)
    }

    @Test
    fun encodeIntegerAddsLeadingZeroWhenHighBitSet() {
        // 0x80 has high bit set, should get leading zero for positive representation
        val encoded = Asn1Encoder.encodeInteger(byteArrayOf(0x80.toByte()))
        val parsed = Asn1Parser.parse(encoded)
        assertEquals(Asn1Tag.INTEGER, parsed.tag)
        assertEquals(2, parsed.rawValue.size)
        assertEquals(0x00, parsed.rawValue[0].toInt() and 0xFF)
        assertEquals(0x80, parsed.rawValue[1].toInt() and 0xFF)
    }

    @Test
    fun encodeIntegerNoLeadingZeroWhenHighBitClear() {
        val encoded = Asn1Encoder.encodeInteger(byteArrayOf(0x7F))
        val parsed = Asn1Parser.parse(encoded)
        assertEquals(Asn1Tag.INTEGER, parsed.tag)
        assertEquals(1, parsed.rawValue.size)
        assertEquals(0x7F, parsed.rawValue[0].toInt() and 0xFF)
    }

    @Test
    fun encodeLargeInteger() {
        val bigValue = byteArrayOf(0x00, 0xFF.toByte(), 0xAB.toByte(), 0xCD.toByte())
        val encoded = Asn1Encoder.encodeInteger(bigValue)
        val parsed = Asn1Parser.parse(encoded)
        assertEquals(Asn1Tag.INTEGER, parsed.tag)
        assertTrue(parsed.rawValue.contentEquals(bigValue))
    }

    // ── encodeOctetString ──────────────────────────────────────────

    @Test
    fun encodeOctetStringRoundtrip() {
        val data = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x05)
        val encoded = Asn1Encoder.encodeOctetString(data)
        val parsed = Asn1Parser.parse(encoded)
        assertEquals(Asn1Tag.OCTET_STRING, parsed.tag)
        assertTrue(parsed.rawValue.contentEquals(data))
    }

    @Test
    fun encodeEmptyOctetString() {
        val encoded = Asn1Encoder.encodeOctetString(byteArrayOf())
        val parsed = Asn1Parser.parse(encoded)
        assertEquals(Asn1Tag.OCTET_STRING, parsed.tag)
        assertEquals(0, parsed.rawValue.size)
    }

    // ── encodeOid ──────────────────────────────────────────────────

    @Test
    fun encodeOidAndDecodeRoundtrip() {
        val oid = Oid.fromDotNotation("1.2.840.113549.1.1.11") // SHA256withRSA
        val encoded = Asn1Encoder.encodeOid(oid)
        val parsed = Asn1Parser.parse(encoded)
        assertEquals(Asn1Tag.OID, parsed.tag)
        val decoded = Oid.fromDer(parsed.rawValue)
        assertEquals(oid, decoded)
    }

    @Test
    fun encodeSimpleOidRoundtrip() {
        val oid = Oid.fromDotNotation("1.3.6.1.5.5.7.48.1") // OCSP
        val encoded = Asn1Encoder.encodeOid(oid)
        val parsed = Asn1Parser.parse(encoded)
        assertEquals(Asn1Tag.OID, parsed.tag)
        val decoded = Oid.fromDer(parsed.rawValue)
        assertEquals(oid, decoded)
    }

    @Test
    fun encodeSha1OidRoundtrip() {
        val oid = Oid.fromDotNotation("1.3.14.3.2.26") // SHA-1
        val encoded = Asn1Encoder.encodeOid(oid)
        val parsed = Asn1Parser.parse(encoded)
        val decoded = Oid.fromDer(parsed.rawValue)
        assertEquals(oid, decoded)
    }

    // ── encodeSequence ─────────────────────────────────────────────

    @Test
    fun encodeSequenceRoundtrip() {
        val int1 = Asn1Encoder.encodeInteger(byteArrayOf(0x05))
        val int2 = Asn1Encoder.encodeInteger(byteArrayOf(0x0A))
        val seq = Asn1Encoder.encodeSequence(int1, int2)
        val parsed = Asn1Parser.parse(seq)

        assertEquals(Asn1Tag.SEQUENCE, parsed.tag)
        assertTrue(parsed.isConstructed)
        assertEquals(2, parsed.children.size)
        assertEquals(Asn1Tag.INTEGER, parsed.childAt(0)!!.tag)
        assertEquals(Asn1Tag.INTEGER, parsed.childAt(1)!!.tag)
    }

    @Test
    fun encodeEmptySequence() {
        val seq = Asn1Encoder.encodeSequence()
        val parsed = Asn1Parser.parse(seq)
        assertEquals(Asn1Tag.SEQUENCE, parsed.tag)
        assertEquals(0, parsed.children.size)
    }

    // ── encodeBitString ────────────────────────────────────────────

    @Test
    fun encodeBitStringRoundtrip() {
        val data = byteArrayOf(0xAB.toByte(), 0xCD.toByte())
        val encoded = Asn1Encoder.encodeBitString(data)
        val parsed = Asn1Parser.parse(encoded)
        assertEquals(Asn1Tag.BIT_STRING, parsed.tag)
        // rawValue includes the unused-bits byte (0x00) prepended
        assertEquals(0x00, parsed.rawValue[0].toInt() and 0xFF)
        assertEquals(0xAB.toByte(), parsed.rawValue[1])
        assertEquals(0xCD.toByte(), parsed.rawValue[2])
    }

    // ── encodeContextSpecific ──────────────────────────────────────

    @Test
    fun encodeContextSpecificPrimitive() {
        val content = byteArrayOf(0x01, 0x02)
        val encoded = Asn1Encoder.encodeContextSpecific(0, false, content)
        val parsed = Asn1Parser.parse(encoded)
        assertEquals(Asn1Tag.TagClass.CONTEXT_SPECIFIC, parsed.tag.tagClass)
        assertEquals(0, parsed.tag.tagNumber)
        assertEquals(false, parsed.tag.isConstructed)
    }

    @Test
    fun encodeContextSpecificConstructed() {
        val inner = Asn1Encoder.encodeNull()
        val encoded = Asn1Encoder.encodeContextSpecific(2, true, inner)
        val parsed = Asn1Parser.parse(encoded)
        assertEquals(Asn1Tag.TagClass.CONTEXT_SPECIFIC, parsed.tag.tagClass)
        assertEquals(2, parsed.tag.tagNumber)
        assertTrue(parsed.tag.isConstructed)
    }

    // ── encodeEnumerated ───────────────────────────────────────────

    @Test
    fun encodeEnumeratedZero() {
        val encoded = Asn1Encoder.encodeEnumerated(0)
        val parsed = Asn1Parser.parse(encoded)
        assertEquals(Asn1Tag.TagClass.UNIVERSAL, parsed.tag.tagClass)
        assertEquals(0x0A, parsed.tag.tagNumber)
        assertEquals(0x00, parsed.rawValue[0].toInt() and 0xFF)
    }

    @Test
    fun encodeEnumeratedNonZero() {
        val encoded = Asn1Encoder.encodeEnumerated(3)
        val parsed = Asn1Parser.parse(encoded)
        assertEquals(0x0A, parsed.tag.tagNumber)
        assertEquals(0x03, parsed.rawValue[0].toInt() and 0xFF)
    }

    // ── encodeLength ───────────────────────────────────────────────

    @Test
    fun encodeLengthShortForm() {
        val len = Asn1Encoder.encodeLength(10)
        assertEquals(1, len.size)
        assertEquals(10, len[0].toInt() and 0xFF)
    }

    @Test
    fun encodeLengthBoundaryAt127() {
        val len = Asn1Encoder.encodeLength(127)
        assertEquals(1, len.size)
        assertEquals(127, len[0].toInt() and 0xFF)
    }

    @Test
    fun encodeLengthLongFormOneBytePayload() {
        val len = Asn1Encoder.encodeLength(128)
        assertEquals(2, len.size)
        assertEquals(0x81, len[0].toInt() and 0xFF)
        assertEquals(128, len[1].toInt() and 0xFF)
    }

    @Test
    fun encodeLengthLongFormTwoBytePayload() {
        val len = Asn1Encoder.encodeLength(256)
        assertEquals(3, len.size)
        assertEquals(0x82, len[0].toInt() and 0xFF)
        assertEquals(0x01, len[1].toInt() and 0xFF)
        assertEquals(0x00, len[2].toInt() and 0xFF)
    }

    // ── Complex roundtrip ──────────────────────────────────────────

    @Test
    fun complexNestedStructureRoundtrip() {
        // Build: SEQUENCE { OID sha1, NULL }
        val oid = Oid.fromDotNotation("1.3.14.3.2.26")
        val algId = Asn1Encoder.encodeSequence(
            Asn1Encoder.encodeOid(oid),
            Asn1Encoder.encodeNull(),
        )

        // Wrap in another SEQUENCE with OCTET STRING
        val data = byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte())
        val outer = Asn1Encoder.encodeSequence(
            algId,
            Asn1Encoder.encodeOctetString(data),
        )

        val parsed = Asn1Parser.parse(outer)
        assertEquals(Asn1Tag.SEQUENCE, parsed.tag)
        assertEquals(2, parsed.children.size)

        // First child is the AlgorithmIdentifier SEQUENCE
        val innerSeq = parsed.childAt(0)!!
        assertEquals(Asn1Tag.SEQUENCE, innerSeq.tag)
        assertEquals(2, innerSeq.children.size)

        val parsedOid = Oid.fromDer(innerSeq.childAt(0)!!.rawValue)
        assertEquals(oid, parsedOid)
        assertEquals(Asn1Tag.NULL, innerSeq.childAt(1)!!.tag)

        // Second child is the OCTET STRING
        val octet = parsed.childAt(1)!!
        assertEquals(Asn1Tag.OCTET_STRING, octet.tag)
        assertTrue(octet.rawValue.contentEquals(data))
    }
}
