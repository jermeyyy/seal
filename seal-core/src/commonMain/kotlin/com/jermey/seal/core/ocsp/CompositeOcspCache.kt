package com.jermey.seal.core.ocsp

/**
 * Composite cache that checks memory first, then disk.
 * Writes go to both layers.
 */
internal class CompositeOcspCache(
    private val memoryCache: OcspCache?,
    private val diskCache: OcspCache?,
) : OcspCache {
    override suspend fun get(key: OcspCacheKey): CachedOcspResponse? {
        memoryCache?.get(key)?.let { return it }
        diskCache?.get(key)?.let { response ->
            memoryCache?.put(key, response)
            return response
        }
        return null
    }

    override suspend fun put(key: OcspCacheKey, response: CachedOcspResponse) {
        memoryCache?.put(key, response)
        diskCache?.put(key, response)
    }

    override suspend fun clear() {
        memoryCache?.clear()
        diskCache?.clear()
    }
}
