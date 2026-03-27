package com.jermey.seal.core.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

class OcspFallbackConfigurationBuilderTest {

    // ── Default values ─────────────────────────────────────────────

    @Test
    fun defaultValuesAreCorrect() {
        val config = OcspFallbackConfigurationBuilder().build()

        assertFalse(config.enabled)
        assertEquals(OcspFailurePolicy.FOLLOW_FAIL_ON_ERROR, config.failurePolicy)
    }

    @Test
    fun defaultOcspConfigHasCorrectDefaults() {
        val config = OcspFallbackConfigurationBuilder().build()

        // ocspConfig should be disabled (matches enabled = false)
        assertFalse(config.ocspConfig.enabled)
        assertTrue(config.ocspConfig.checkRevocation)
        assertTrue(config.ocspConfig.extractScts)
    }

    // ── Custom values ──────────────────────────────────────────────

    @Test
    fun enabledPropagates() {
        val config = OcspFallbackConfigurationBuilder().apply {
            enabled = true
        }.build()

        assertTrue(config.enabled)
        assertTrue(config.ocspConfig.enabled)
    }

    @Test
    fun disabledPropagates() {
        val config = OcspFallbackConfigurationBuilder().apply {
            enabled = false
        }.build()

        assertFalse(config.enabled)
        assertFalse(config.ocspConfig.enabled)
    }

    @Test
    fun failurePolicyCustomValue() {
        val config = OcspFallbackConfigurationBuilder().apply {
            failurePolicy = OcspFailurePolicy.STRICT
        }.build()

        assertEquals(OcspFailurePolicy.STRICT, config.failurePolicy)
    }

    @Test
    fun failurePolicyLenient() {
        val config = OcspFallbackConfigurationBuilder().apply {
            failurePolicy = OcspFailurePolicy.LENIENT
        }.build()

        assertEquals(OcspFailurePolicy.LENIENT, config.failurePolicy)
    }

    // ── Shortcut: activeRequests ────────────────────────────────────

    @Test
    fun activeRequestsShortcut() {
        val config = OcspFallbackConfigurationBuilder().apply {
            enabled = true
            activeRequests {
                connectTimeout = 3.seconds
                readTimeout = 7.seconds
            }
        }.build()

        assertEquals(3.seconds, config.ocspConfig.activeRequests.connectTimeout)
        assertEquals(7.seconds, config.ocspConfig.activeRequests.readTimeout)
    }

    @Test
    fun activeRequestsDisabled() {
        val config = OcspFallbackConfigurationBuilder().apply {
            activeRequests {
                enabled = false
            }
        }.build()

        assertFalse(config.ocspConfig.activeRequests.enabled)
    }

    // ── Shortcut: cache ────────────────────────────────────────────

    @Test
    fun cacheShortcut() {
        val config = OcspFallbackConfigurationBuilder().apply {
            enabled = true
            cache {
                inMemory = true
                disk = false
                ttl = 12.hours
            }
        }.build()

        assertTrue(config.ocspConfig.cache.inMemory)
        assertFalse(config.ocspConfig.cache.disk)
        assertEquals(12.hours, config.ocspConfig.cache.ttl)
    }

    // ── Full DSL ───────────────────────────────────────────────────

    @Test
    fun fullDslConfiguration() {
        val config = OcspFallbackConfigurationBuilder().apply {
            enabled = true
            failurePolicy = OcspFailurePolicy.STRICT
            activeRequests {
                connectTimeout = 3.seconds
                readTimeout = 7.seconds
            }
            cache {
                inMemory = true
                disk = false
                ttl = 12.hours
            }
        }.build()

        assertTrue(config.enabled)
        assertEquals(OcspFailurePolicy.STRICT, config.failurePolicy)
        assertTrue(config.ocspConfig.enabled)
        assertEquals(3.seconds, config.ocspConfig.activeRequests.connectTimeout)
        assertEquals(7.seconds, config.ocspConfig.activeRequests.readTimeout)
        assertTrue(config.ocspConfig.cache.inMemory)
        assertFalse(config.ocspConfig.cache.disk)
        assertEquals(12.hours, config.ocspConfig.cache.ttl)
    }

    // ── ocsp {} block ──────────────────────────────────────────────

    @Test
    fun ocspBlockConfiguresUnderlyingSettings() {
        val config = OcspFallbackConfigurationBuilder().apply {
            enabled = true
            ocsp {
                checkRevocation = false
                extractScts = false
                includeNonce = false
            }
        }.build()

        assertFalse(config.ocspConfig.checkRevocation)
        assertFalse(config.ocspConfig.extractScts)
        assertFalse(config.ocspConfig.includeNonce)
    }
}
