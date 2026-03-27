package com.jermey.seal.core.ocsp

import kotlinx.datetime.Instant

/**
 * Cache key for OCSP responses, derived from the certificate's identity.
 */
public class OcspCacheKey(public val certHash: String) {
    override fun equals(other: Any?): Boolean =
        other is OcspCacheKey && certHash == other.certHash

    override fun hashCode(): Int = certHash.hashCode()
    override fun toString(): String = "OcspCacheKey($certHash)"
}

/**
 * A cached OCSP response with metadata.
 */
public class CachedOcspResponse(
    /** Raw DER-encoded OCSP response bytes. */
    public val responseBytes: ByteArray,
    /** When this response was fetched/cached. */
    public val fetchedAt: Instant,
)

/**
 * Cache interface for storing OCSP responses.
 */
public interface OcspCache {
    /** Retrieve a cached OCSP response, or null if not cached or expired. */
    public suspend fun get(key: OcspCacheKey): CachedOcspResponse?

    /** Store an OCSP response in the cache. */
    public suspend fun put(key: OcspCacheKey, response: CachedOcspResponse)

    /** Clear all cached responses. */
    public suspend fun clear()
}
