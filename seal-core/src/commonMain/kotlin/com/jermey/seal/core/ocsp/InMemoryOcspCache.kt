package com.jermey.seal.core.ocsp

import kotlin.time.Clock
import kotlin.time.Duration
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * In-memory OCSP response cache with TTL-based expiration.
 */
internal class InMemoryOcspCache(
    private val ttl: Duration,
    private val clock: Clock = Clock.System,
) : OcspCache {
    private val mutex = Mutex()
    private val cache = mutableMapOf<OcspCacheKey, CachedOcspResponse>()

    override suspend fun get(key: OcspCacheKey): CachedOcspResponse? = mutex.withLock {
        val entry = cache[key] ?: return@withLock null
        val age = clock.now() - entry.fetchedAt
        if (age > ttl) {
            cache.remove(key)
            return@withLock null
        }
        entry
    }

    override suspend fun put(key: OcspCacheKey, response: CachedOcspResponse): Unit = mutex.withLock {
        cache[key] = response
    }

    override suspend fun clear(): Unit = mutex.withLock {
        cache.clear()
    }
}
