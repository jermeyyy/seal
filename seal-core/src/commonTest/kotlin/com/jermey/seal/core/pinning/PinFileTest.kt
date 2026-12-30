package com.jermey.seal.core.pinning

import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.time.Instant

class PinFileTest {
    @Test
    fun readsEnvelopeBytesExactly() {
        val payload = " {\"a\" : 1}\n".encodeToByteArray()
        val signature = byteArrayOf(1, 2, 3)
        val file = """{"payload":"${Base64.encode(payload)}","signature":"${Base64.encode(signature)}","x":1}"""
        val signed = SignedPins.fromFile(file.encodeToByteArray())
        assertContentEquals(payload, signed.payload)
        assertContentEquals(signature, signed.signature)
    }

    @Test
    fun rejectsBrokenEnvelope() {
        listOf("", "<html>", "{}", """{"payload":"%","signature":"AQID"}""").forEach {
            assertFailsWith<IllegalArgumentException>(it) { SignedPins.fromFile(it.encodeToByteArray()) }
        }
    }

    @Test
    fun readsPayload() {
        val set = PinFile.parsePayload(pinFilePayload(sequence = 7, refreshAfter = "2027-01-06T00:00:00Z", enforce = false))
        assertEquals(7, set.sequence)
        assertEquals(Instant.parse("2027-01-06T00:00:00Z"), set.refreshAfter)
        assertEquals(HostPins(HOST, listOf(fakePin("server")), listOf(fakePin("upcoming")), enforce = false), set.hosts.single())
        assertFalse(set.hosts.single().enforce)
    }

    @Test
    fun rejectsOtherFormats() {
        val other = pinFilePayload().decodeToString().replace("\"format\":1", "\"format\":2")
        assertFailsWith<IllegalArgumentException> { PinFile.parsePayload(other.encodeToByteArray()) }
    }

    @Test
    fun rejectsPayloadWithoutNext() {
        val payload = """{"format":1,"sequence":1,"hosts":[{"host":"$HOST","current":["${fakePin("a")}"]}]}"""
        assertFailsWith<IllegalArgumentException> { PinFile.parsePayload(payload.encodeToByteArray()) }
    }

    @Test
    fun laterChangesToTheBuffersDoNotReachSignedPins() {
        val payload = byteArrayOf(1)
        val signature = byteArrayOf(2)
        val signed = SignedPins(payload, signature)
        payload[0] = 9
        signature[0] = 9
        assertContentEquals(byteArrayOf(1), signed.payload)
        assertContentEquals(byteArrayOf(2), signed.signature)
    }
}
