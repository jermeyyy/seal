package com.jermey.seal.core.ocsp

import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class JvmDiskOcspCacheTest {

    private lateinit var tempDir: File

    private class TestClock(var currentTime: Instant = Clock.System.now()) : Clock {
        override fun now(): Instant = currentTime

        fun advance(duration: kotlin.time.Duration) {
            currentTime = currentTime + duration
        }
    }

    @BeforeTest
    fun setUp() {
        tempDir = File(System.getProperty("java.io.tmpdir"), "seal-cache-test-${System.nanoTime()}")
        tempDir.mkdirs()
    }

    @AfterTest
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun createKey(id: String) = OcspCacheKey(id)

    private fun createResponse(data: String = "test", fetchedAt: Instant): CachedOcspResponse =
        CachedOcspResponse(
            responseBytes = data.encodeToByteArray(),
            fetchedAt = fetchedAt,
        )

    @Test
    fun putAndGetReturnsEntry(): Unit = runTest {
        val clock = TestClock()
        val cache = JvmDiskOcspCache(cacheDir = tempDir, ttl = 1.hours, clock = clock)
        val key = createKey("cert-hash-1")
        val response = createResponse(fetchedAt = clock.now())

        cache.put(key, response)
        val result = cache.get(key)

        assertNotNull(result)
        assertEquals("test", result.responseBytes.decodeToString())
    }

    @Test
    fun getReturnsNullForUnknownKey(): Unit = runTest {
        val clock = TestClock()
        val cache = JvmDiskOcspCache(cacheDir = tempDir, ttl = 1.hours, clock = clock)

        val result = cache.get(createKey("nonexistent"))
        assertNull(result)
    }

    @Test
    fun getReturnsNullAfterTtlExpires(): Unit = runTest {
        val clock = TestClock()
        val cache = JvmDiskOcspCache(cacheDir = tempDir, ttl = 10.minutes, clock = clock)
        val key = createKey("cert-hash-1")
        val response = createResponse(fetchedAt = clock.now())

        cache.put(key, response)
        clock.advance(11.minutes)

        val result = cache.get(key)
        assertNull(result)
    }

    @Test
    fun getReturnsEntryBeforeTtlExpires(): Unit = runTest {
        val clock = TestClock()
        val cache = JvmDiskOcspCache(cacheDir = tempDir, ttl = 10.minutes, clock = clock)
        val key = createKey("cert-hash-1")
        val response = createResponse(fetchedAt = clock.now())

        cache.put(key, response)
        clock.advance(9.minutes)

        val result = cache.get(key)
        assertNotNull(result)
    }

    @Test
    fun clearRemovesAllFiles(): Unit = runTest {
        val clock = TestClock()
        val cache = JvmDiskOcspCache(cacheDir = tempDir, ttl = 1.hours, clock = clock)

        cache.put(createKey("key1"), createResponse("resp1", fetchedAt = clock.now()))
        cache.put(createKey("key2"), createResponse("resp2", fetchedAt = clock.now()))

        cache.clear()

        assertNull(cache.get(createKey("key1")))
        assertNull(cache.get(createKey("key2")))
    }

    @Test
    fun differentKeysAreIndependent(): Unit = runTest {
        val clock = TestClock()
        val cache = JvmDiskOcspCache(cacheDir = tempDir, ttl = 1.hours, clock = clock)

        cache.put(createKey("cert-1"), createResponse("response-1", fetchedAt = clock.now()))
        cache.put(createKey("cert-2"), createResponse("response-2", fetchedAt = clock.now()))

        val result1 = cache.get(createKey("cert-1"))
        val result2 = cache.get(createKey("cert-2"))

        assertNotNull(result1)
        assertNotNull(result2)
        assertEquals("response-1", result1.responseBytes.decodeToString())
        assertEquals("response-2", result2.responseBytes.decodeToString())
    }
}
