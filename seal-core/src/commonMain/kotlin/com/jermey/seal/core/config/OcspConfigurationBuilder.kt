package com.jermey.seal.core.config

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

public class ActiveOcspRequestsConfigBuilder {
    public var enabled: Boolean = true
    public var connectTimeout: Duration = 5.seconds
    public var readTimeout: Duration = 10.seconds

    public fun build(): ActiveOcspRequestsConfig = ActiveOcspRequestsConfig(
        enabled = enabled,
        connectTimeout = connectTimeout,
        readTimeout = readTimeout,
    )
}

public class OcspCacheConfigBuilder {
    public var inMemory: Boolean = true
    public var disk: Boolean = true
    public var ttl: Duration = 24.hours

    public fun build(): OcspCacheConfig = OcspCacheConfig(
        inMemory = inMemory,
        disk = disk,
        ttl = ttl,
    )
}

/**
 * DSL builder for standalone [OcspConfiguration].
 */
public class OcspConfigurationBuilder {
    public var enabled: Boolean = false
    public var checkRevocation: Boolean = true
    public var extractScts: Boolean = true
    public var includeNonce: Boolean = true
    public var failOnError: Boolean = false

    private var activeRequestsConfig: ActiveOcspRequestsConfig = ActiveOcspRequestsConfig()
    private var cacheConfig: OcspCacheConfig = OcspCacheConfig()

    public fun activeRequests(block: ActiveOcspRequestsConfigBuilder.() -> Unit) {
        activeRequestsConfig = ActiveOcspRequestsConfigBuilder().apply(block).build()
    }

    public fun cache(block: OcspCacheConfigBuilder.() -> Unit) {
        cacheConfig = OcspCacheConfigBuilder().apply(block).build()
    }

    public fun build(): OcspConfiguration = OcspConfiguration(
        enabled = enabled,
        checkRevocation = checkRevocation,
        extractScts = extractScts,
        activeRequests = activeRequestsConfig,
        cache = cacheConfig,
        includeNonce = includeNonce,
        failOnError = failOnError,
    )
}
