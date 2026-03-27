package com.jermey.seal.core.ocsp

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class InMemoryOcspCacheTest {

    // ── Test clock with controllable time ──────────────────────────

    private class TestClock(var currentTime: Instant = Clock.System.now()) : Clock {
        override fun now(): Instant = currentTime

        fun advance(duration: kotlin.time.Duration) {
            currentTime = currentTime + duration
        }
    }

    // ── Helpers ─────────────────────────────────────────────────────

    private fun createKey(id: String) = OcspCacheKey(id)

    private fun createResponse(data: String = "test", fetchedAt: Instant): CachedOcspResponse =
        CachedOcspResponse(
            responseBytes = data.encodeToByteArray(),
            fetchedAt = fetchedAt,
        )

    // ── Tests ──────────────────────────────────────────────────────

    @Test
    fun putAndGetReturnsEntry() {
        runTest {
            val clock = TestClock()
            val cache = InMemoryOcspCache(ttl = 1.hours, clock = clock)
            val key = createKey("cert-hash-1")
            val response = createResponse(fetchedAt = clock.now())

            cache.put(key, response)
            val result = cache.get(key)

            assertNotNull(result)
            assertEquals(response.responseBytes.decodeToString(), result.responseBytes.decodeToString())
        }
    }

    @Test
    fun getReturnsNullForUnknownKey() {
        runTest {
            val clock = TestClock()
            val cache = InMemoryOcspCache(ttl = 1.hours, clock = clock)

            val result = cache.get(createKey("nonexistent"))
            assertNull(result)
        }
    }

    @Test
    fun getReturnsNullAfterTtlExpires() {
        runTest {
            val clock = TestClock()
            val cache = InMemoryOcspCache(ttl = 10.minutes, clock = clock)
            val key = createKey("cert-hash-1")
            val response = createResponse(fetchedAt = clock.now())

            cache.put(key, response)

            // Advance past TTL
            clock.advance(11.minutes)

            val result = cache.get(key)
            assertNull(result)
        }
    }

    @Test
    fun getReturnsEntryBeforeTtlExpires() {
        runTest {
            val clock = TestClock()
            val cache = InMemoryOcspCache(ttl = 10.minutes, clock = clock)
            val key = createKey("cert-hash-1")
            val response = createResponse(fetchedAt = clock.now())

            cache.put(key, response)

            // Advance but not past TTL
            clock.advance(9.minutes)

            val result = cache.get(key)
            assertNotNull(result)
        }
    }

    @Test
    fun clearRemovesAllEntries() {
        runTest {
            val clock = TestClock()
            val cache = InMemoryOcspCache(ttl = 1.hours, clock = clock)

            cache.put(createKey("key1"), createResponse("resp1", fetchedAt = clock.now()))
            cache.put(createKey("key2"), createResponse("resp2", fetchedAt = clock.now()))

            cache.clear()

            assertNull(cache.get(createKey("key1")))
            assertNull(cache.get(createKey("key2")))
        }
    }

    @Test
    fun differentKeysAreIndependent() {
        runTest {
            val clock = TestClock()
            val cache = InMemoryOcspCache(ttl = 1.hours, clock = clock)
            val key1 = createKey("cert-1")
            val key2 = createKey("cert-2")

            cache.put(key1, createResponse("response-1", fetchedAt = clock.now()))
            cache.put(key2, createResponse("response-2", fetchedAt = clock.now()))

            val result1 = cache.get(key1)
            val result2 = cache.get(key2)

            assertNotNull(result1)
            assertNotNull(result2)
            assertEquals("response-1", result1.responseBytes.decodeToString())
            assertEquals("response-2", result2.responseBytes.decodeToString())
        }
    }

    @Test
    fun putOverwritesExistingEntry() {
        runTest {
            val clock = TestClock()
            val cache = InMemoryOcspCache(ttl = 1.hours, clock = clock)
            val key = createKey("cert-hash")

            cache.put(key, createResponse("old", fetchedAt = clock.now()))
            cache.put(key, createResponse("new", fetchedAt = clock.now()))

            val result = cache.get(key)
            assertNotNull(result)
            assertEquals("new", result.responseBytes.decodeToString())
        }
    }

    @Test
    fun expiredEntryIsEvictedOnGet() {
        runTest {
            val clock = TestClock()
            val cache = InMemoryOcspCache(ttl = 5.seconds, clock = clock)
            val key = createKey("cert-hash")

            cache.put(key, createResponse(fetchedAt = clock.now()))
            clock.advance(6.seconds)

            // First get should return null and evict
            assertNull(cache.get(key))

            // Put a new entry — should work fine
            cache.put(key, createResponse("fresh", fetchedAt = clock.now()))
            assertNotNull(cache.get(key))
        }
    }
}
