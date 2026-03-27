package com.jermey.seal.core.asn1

/**
 * Minimal ASN.1 DER encoder for building structured DER content.
 */
internal object Asn1Encoder {
    /** Encode DER length octets. */
    fun encodeLength(length: Int): ByteArray {
        return when {
            length < 0x80 -> byteArrayOf(length.toByte())
            length <= 0xFF -> byteArrayOf(0x81.toByte(), length.toByte())
            length <= 0xFFFF -> byteArrayOf(0x82.toByte(), (length shr 8).toByte(), length.toByte())
            length <= 0xFFFFFF -> byteArrayOf(
                0x83.toByte(),
                (length shr 16).toByte(),
                (length shr 8).toByte(),
                length.toByte(),
            )
            else -> byteArrayOf(
                0x84.toByte(),
                (length shr 24).toByte(),
                (length shr 16).toByte(),
                (length shr 8).toByte(),
                length.toByte(),
            )
        }
    }

    /** Encode tag byte(s) for a given [Asn1Tag]. */
    fun encodeTag(tag: Asn1Tag): ByteArray {
        val classBits = tag.tagClass.mask
        val constructedBit = if (tag.isConstructed) 0x20 else 0x00
        return if (tag.tagNumber < 0x1F) {
            byteArrayOf((classBits or constructedBit or tag.tagNumber).toByte())
        } else {
            // Long-form tag encoding
            val firstByte = (classBits or constructedBit or 0x1F).toByte()
            val stack = mutableListOf<Byte>()
            var n = tag.tagNumber
            stack.add((n and 0x7F).toByte())
            n = n shr 7
            while (n > 0) {
                stack.add(((n and 0x7F) or 0x80).toByte())
                n = n shr 7
            }
            val tagBytes = mutableListOf(firstByte)
            tagBytes.addAll(stack.reversed())
            tagBytes.toByteArray()
        }
    }

    /** Encode tag + length + value into a DER TLV. */
    fun encodeTlv(tag: Asn1Tag, value: ByteArray): ByteArray {
        val tagBytes = encodeTag(tag)
        val lengthBytes = encodeLength(value.size)
        return tagBytes + lengthBytes + value
    }

    /** Encode a SEQUENCE wrapping the given content bytes. */
    fun encodeSequence(vararg elements: ByteArray): ByteArray {
        val content = elements.fold(byteArrayOf()) { acc, bytes -> acc + bytes }
        return encodeTlv(Asn1Tag.SEQUENCE, content)
    }

    /** Encode an OCTET STRING. */
    fun encodeOctetString(value: ByteArray): ByteArray =
        encodeTlv(Asn1Tag.OCTET_STRING, value)

    /** Encode an OID from an [Oid] instance. */
    fun encodeOid(oid: Oid): ByteArray {
        val components = oid.components
        if (components.size < 2) throw Asn1ParseException("OID must have at least 2 components")
        val firstByte = (components[0] * 40 + components[1]).toByte()
        val result = mutableListOf(firstByte)
        for (i in 2 until components.size) {
            val value = components[i]
            if (value < 0x80) {
                result.add(value.toByte())
            } else {
                val bytes = mutableListOf<Byte>()
                var v = value
                bytes.add((v and 0x7F).toByte())
                v = v shr 7
                while (v > 0) {
                    bytes.add(((v and 0x7F) or 0x80).toByte())
                    v = v shr 7
                }
                result.addAll(bytes.reversed())
            }
        }
        return encodeTlv(Asn1Tag.OID, result.toByteArray())
    }

    /** Encode an INTEGER from a [ByteArray] (big-endian, already 2's complement). */
    fun encodeInteger(value: ByteArray): ByteArray {
        // Ensure proper encoding: add leading zero if high bit is set
        val encoded = if (value.isNotEmpty() && value[0].toInt() and 0x80 != 0) {
            byteArrayOf(0) + value
        } else {
            value
        }
        return encodeTlv(Asn1Tag.INTEGER, encoded)
    }

    /** Encode a BIT STRING with zero unused bits. */
    fun encodeBitString(value: ByteArray): ByteArray =
        encodeTlv(Asn1Tag.BIT_STRING, byteArrayOf(0x00) + value)

    /** Encode a context-specific tag wrapping content. */
    fun encodeContextSpecific(tagNumber: Int, constructed: Boolean, content: ByteArray): ByteArray {
        val tag = Asn1Tag.contextSpecific(tagNumber, constructed)
        return encodeTlv(tag, content)
    }

    /** Encode NULL. */
    fun encodeNull(): ByteArray = encodeTlv(Asn1Tag.NULL, byteArrayOf())

    /** Encode an ENUMERATED value. */
    fun encodeEnumerated(value: Int): ByteArray {
        val tag = Asn1Tag(Asn1Tag.TagClass.UNIVERSAL, false, 0x0A)
        return encodeTlv(tag, encodeIntegerBytes(value))
    }

    /** Helper: encode an integer as minimal big-endian 2's complement bytes. */
    private fun encodeIntegerBytes(value: Int): ByteArray {
        if (value == 0) return byteArrayOf(0)
        val bytes = mutableListOf<Byte>()
        var v = value
        while (v != 0 && v != -1) {
            bytes.add(0, (v and 0xFF).toByte())
            v = v shr 8
        }
        if (bytes.isEmpty()) bytes.add(0)
        // Add sign byte if needed
        if (value > 0 && bytes[0].toInt() and 0x80 != 0) bytes.add(0, 0)
        if (value < 0 && bytes[0].toInt() and 0x80 == 0) bytes.add(0, 0xFF.toByte())
        return bytes.toByteArray()
    }
}
