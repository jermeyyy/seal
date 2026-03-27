package com.jermey.seal.core.config

/**
 * Configuration for OCSP fallback within CT verification.
 * Wraps [OcspConfiguration] and adds CT-fallback-specific behavior.
 */
public data class OcspFallbackConfiguration(
    /** Whether OCSP fallback is enabled within CT verification. */
    public val enabled: Boolean = false,
    /** The underlying OCSP verification configuration (shared settings). */
    public val ocspConfig: OcspConfiguration = OcspConfiguration(),
    /** Behavior when OCSP fallback itself fails. */
    public val failurePolicy: OcspFailurePolicy = OcspFailurePolicy.FOLLOW_FAIL_ON_ERROR,
)
