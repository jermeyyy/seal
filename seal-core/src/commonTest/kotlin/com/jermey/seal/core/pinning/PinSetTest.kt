package com.jermey.seal.core.pinning

import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class PinSetTest {
    private val a = Base64.encode(ByteArray(32) { 1 })
    private val b = Base64.encode(ByteArray(32) { 2 })

    @Test
    fun acceptsApplePlainValueAndOkHttpPrefixAsTheSamePin() {
        assertEquals(HostPins(HOST, listOf(a), listOf(b)), HostPins(HOST, listOf("sha256/$a"), listOf("sha256/$b")))
    }

    @Test
    fun rejectsValuesThatAreNotSha256Hashes() {
        listOf("", "sha256/", "sha1/$a", Base64.encode(ByteArray(20)), "not base64!").forEach { bad ->
            assertFailsWith<IllegalArgumentException>(bad) { HostPins(HOST, listOf(bad), listOf(b)) }
        }
    }

    @Test
    fun requiresCurrentAndNext() {
        assertFailsWith<IllegalArgumentException> { HostPins(HOST, emptyList(), listOf(b)) }
        assertFailsWith<IllegalArgumentException> { HostPins(HOST, listOf(a), emptyList()) }
    }

    @Test
    fun rejectsNextThatOnlyRepeatsCurrent() {
        assertFailsWith<IllegalArgumentException> { HostPins(HOST, listOf(a), listOf("sha256/$a")) }
    }

    @Test
    fun rejectsTheSameHostTwice() {
        assertFailsWith<IllegalArgumentException> {
            PinSet(1, listOf(HostPins(HOST, listOf(a), listOf(b)), HostPins(HOST.uppercase(), listOf(b), listOf(a))))
        }
    }

    @Test
    fun mostSpecificHostEntryWins() {
        val exact = HostPins(HOST, listOf(a), listOf(b))
        val single = HostPins("*.example.com", listOf(b), listOf(a))
        val deep = HostPins("**.example.com", listOf(b), listOf(a), enforce = false)
        val set = PinSet(1, listOf(deep, single, exact))
        assertEquals(exact, set.pinsFor("API.example.com"))
        assertEquals(single, set.pinsFor("www.example.com"))
        assertEquals(deep, set.pinsFor("a.b.example.com"))
        assertNull(set.pinsFor("example.org"))
    }
}
