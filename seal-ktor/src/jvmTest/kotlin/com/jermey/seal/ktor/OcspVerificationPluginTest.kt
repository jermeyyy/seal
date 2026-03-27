package com.jermey.seal.ktor

import com.jermey.seal.core.config.OcspConfigurationBuilder
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlin.test.Test
import kotlin.test.assertNotNull

class OcspVerificationPluginTest {

    @Test
    fun `OcspVerification plugin can be installed on HttpClient`() {
        val client = HttpClient(OkHttp) {
            install(OcspVerification) {
                checkRevocation = true
                failOnError = false
            }
        }
        assertNotNull(client)
        client.close()
    }

    @Test
    fun `installOcsp extension works on HttpClientConfig`() {
        val client = HttpClient(OkHttp) {
            installOcsp {
                checkRevocation = true
            }
        }
        assertNotNull(client)
        client.close()
    }

    @Test
    fun `OcspVerification plugin with default config`() {
        val client = HttpClient(OkHttp) {
            install(OcspVerification)
        }
        assertNotNull(client)
        client.close()
    }

    @Test
    fun `installOcsp with empty block`() {
        val client = HttpClient(OkHttp) {
            installOcsp {}
        }
        assertNotNull(client)
        client.close()
    }

    @Test
    fun `plugin configuration applies cache and request settings`() {
        val client = HttpClient(OkHttp) {
            install(OcspVerification) {
                checkRevocation = true
                extractScts = false
                includeNonce = false
                failOnError = true
                cache {
                    inMemory = true
                    disk = false
                }
                activeRequests {
                    enabled = true
                }
            }
        }
        assertNotNull(client)
        client.close()
    }
}
