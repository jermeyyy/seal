package com.jermey.seal.core.config

/**
 * DSL builder for [OcspFallbackConfiguration].
 * Delegates OCSP-specific settings to [OcspConfigurationBuilder].
 */
public class OcspFallbackConfigurationBuilder {
    public var enabled: Boolean = false
    public var failurePolicy: OcspFailurePolicy = OcspFailurePolicy.FOLLOW_FAIL_ON_ERROR

    private var ocspConfigBuilder: OcspConfigurationBuilder = OcspConfigurationBuilder().apply {
        checkRevocation = true
        extractScts = true
    }

    /** Configure the underlying OCSP verification settings. */
    public fun ocsp(block: OcspConfigurationBuilder.() -> Unit) {
        ocspConfigBuilder.apply(block)
    }

    /** Shortcut: configure active request timeouts. */
    public fun activeRequests(block: ActiveOcspRequestsConfigBuilder.() -> Unit) {
        ocspConfigBuilder.activeRequests(block)
    }

    /** Shortcut: configure cache settings. */
    public fun cache(block: OcspCacheConfigBuilder.() -> Unit) {
        ocspConfigBuilder.cache(block)
    }

    public fun build(): OcspFallbackConfiguration = OcspFallbackConfiguration(
        enabled = enabled,
        ocspConfig = ocspConfigBuilder.build().copy(enabled = enabled),
        failurePolicy = failurePolicy,
    )
}
