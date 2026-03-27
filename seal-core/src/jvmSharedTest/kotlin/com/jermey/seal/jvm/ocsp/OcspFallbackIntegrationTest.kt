package com.jermey.seal.jvm.ocsp

import com.jermey.seal.core.config.OcspConfigurationBuilder
import com.jermey.seal.core.config.OcspFallbackConfigurationBuilder
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class OcspFallbackIntegrationTest {

    @Test
    fun `ocspInterceptor DSL returns Interceptor`() {
        val interceptor = ocspInterceptor {
            checkRevocation = true
            extractScts = true
            failOnError = false
        }
        assertIs<Interceptor>(interceptor)
    }

    @Test
    fun `installOcsp extension adds interceptor to OkHttpClient Builder`() {
        val builder = OkHttpClient.Builder().installOcsp {
            checkRevocation = true
            failOnError = false
        }
        assertNotNull(builder)
        assertIs<OkHttpClient.Builder>(builder)
        val client = builder.build()
        // The OCSP interceptor is added as a network interceptor
        assertTrue(client.networkInterceptors.isNotEmpty())
    }

    @Test
    fun `OcspFallbackConfigurationBuilder builds valid configuration`() {
        val config = OcspFallbackConfigurationBuilder().apply {
            enabled = true
            ocsp {
                checkRevocation = true
                extractScts = true
            }
        }.build()

        assertNotNull(config)
        assertTrue(config.enabled)
        assertTrue(config.ocspConfig.enabled)
        assertTrue(config.ocspConfig.checkRevocation)
        assertTrue(config.ocspConfig.extractScts)
    }

    @Test
    fun `OcspConfigurationBuilder defaults are reasonable`() {
        val config = OcspConfigurationBuilder().build()
        // Default is disabled (fail-open philosophy)
        assertTrue(!config.enabled)
        assertTrue(config.checkRevocation)
        assertTrue(config.extractScts)
        assertTrue(config.includeNonce)
        assertTrue(!config.failOnError)
    }

    @Test
    fun `installOcsp with cache and timeout config`() {
        val builder = OkHttpClient.Builder().installOcsp {
            checkRevocation = true
            cache {
                inMemory = true
                disk = false
            }
            activeRequests {
                enabled = true
            }
        }
        val client = builder.build()
        assertTrue(client.networkInterceptors.isNotEmpty())
    }
}
