package com.jermey.seal.core.config

/**
 * Controls behavior when the OCSP fallback itself fails
 * (e.g., network error, invalid response, no SCTs in response).
 */
public enum class OcspFailurePolicy {
    /** Fail verification if OCSP fallback fails. */
    STRICT,
    /** Pass verification even if OCSP fallback fails (fail-open). */
    LENIENT,
    /** Follow the top-level [CTConfiguration.failOnError] setting. */
    FOLLOW_FAIL_ON_ERROR,
}
