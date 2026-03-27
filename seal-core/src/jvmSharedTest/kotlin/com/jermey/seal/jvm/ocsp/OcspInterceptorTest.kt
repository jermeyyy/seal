package com.jermey.seal.jvm.ocsp

import com.jermey.seal.core.config.OcspConfiguration
import com.jermey.seal.core.config.OcspConfigurationBuilder
import okhttp3.Interceptor
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNotNull

class OcspInterceptorTest {

    @Test
    fun `OcspInterceptor can be created with default configuration`() {
        val config = OcspConfiguration()
        val interceptor = OcspInterceptor(config)
        assertNotNull(interceptor)
    }

    @Test
    fun `OcspInterceptor implements Interceptor interface`() {
        val config = OcspConfiguration()
        val interceptor = OcspInterceptor(config)
        assertIs<Interceptor>(interceptor)
    }

    @Test
    fun `ocspInterceptor DSL creates valid interceptor`() {
        val interceptor = ocspInterceptor {
            checkRevocation = true
            failOnError = false
        }
        assertNotNull(interceptor)
        assertIs<Interceptor>(interceptor)
    }

    @Test
    fun `ocspInterceptor DSL with custom cache config`() {
        val interceptor = ocspInterceptor {
            checkRevocation = true
            cache {
                inMemory = true
                disk = false
            }
            activeRequests {
                enabled = true
            }
        }
        assertNotNull(interceptor)
        assertIs<Interceptor>(interceptor)
    }

    @Test
    fun `OcspConfigurationBuilder produces valid configuration`() {
        val config = OcspConfigurationBuilder().apply {
            enabled = true
            checkRevocation = true
            extractScts = false
            includeNonce = false
            failOnError = true
        }.build()

        assertNotNull(config)
        assertIs<OcspConfiguration>(config)
        kotlin.test.assertTrue(config.enabled)
        kotlin.test.assertTrue(config.checkRevocation)
        kotlin.test.assertFalse(config.extractScts)
        kotlin.test.assertFalse(config.includeNonce)
        kotlin.test.assertTrue(config.failOnError)
    }
}
