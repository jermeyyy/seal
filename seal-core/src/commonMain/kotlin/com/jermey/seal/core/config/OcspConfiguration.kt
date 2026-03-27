package com.jermey.seal.core.config

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

/**
 * Configuration for active OCSP requests (shared between standalone and fallback modes).
 */
public data class ActiveOcspRequestsConfig(
    public val enabled: Boolean = true,
    public val connectTimeout: Duration = 5.seconds,
    public val readTimeout: Duration = 10.seconds,
)

/**
 * Configuration for OCSP response caching.
 */
public data class OcspCacheConfig(
    public val inMemory: Boolean = true,
    public val disk: Boolean = true,
    public val ttl: Duration = 24.hours,
)

/**
 * Standalone OCSP verification configuration.
 * Used directly by OcspVerifier, OcspInterceptor, and the Ktor OCSP plugin.
 * Also reused internally by [OcspFallbackConfiguration].
 */
public data class OcspConfiguration(
    /** Whether OCSP verification is enabled. */
    public val enabled: Boolean = false,
    /** Whether to check certificate revocation status. */
    public val checkRevocation: Boolean = true,
    /** Whether to extract SCTs from OCSP response extensions. */
    public val extractScts: Boolean = true,
    /** Active OCSP request settings (timeouts, enabled). */
    public val activeRequests: ActiveOcspRequestsConfig = ActiveOcspRequestsConfig(),
    /** OCSP response cache settings. */
    public val cache: OcspCacheConfig = OcspCacheConfig(),
    /** Whether to include a nonce in OCSP requests. */
    public val includeNonce: Boolean = true,
    /** Whether to fail the connection on OCSP errors (fail-open by default). */
    public val failOnError: Boolean = false,
)
