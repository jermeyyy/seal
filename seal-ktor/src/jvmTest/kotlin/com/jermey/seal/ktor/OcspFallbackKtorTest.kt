package com.jermey.seal.ktor

import com.jermey.seal.core.config.OcspConfigurationBuilder
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.engine.okhttp.OkHttpConfig
import kotlin.test.Test
import kotlin.test.assertNotNull

class OcspFallbackKtorTest {

    @Test
    fun `CT plugin with ocspFallback block configures correctly`() {
        val client = HttpClient(OkHttp) {
            install(CertificateTransparency) {
                +"*.example.com"
                failOnError = false
                ocspFallback {
                    enabled = true
                }
            }
        }
        assertNotNull(client)
        client.close()
    }

    @Test
    fun `ocspVerification extension on OkHttpConfig works`() {
        val client = HttpClient(OkHttp) {
            ocspVerification {
                checkRevocation = true
                failOnError = false
            }
        }
        assertNotNull(client)
        client.close()
    }

    @Test
    fun `CT plugin without ocspFallback block works`() {
        val client = HttpClient(OkHttp) {
            install(CertificateTransparency) {
                +"*.example.com"
                failOnError = false
            }
        }
        assertNotNull(client)
        client.close()
    }

    @Test
    fun `ocspVerification with detailed config`() {
        val client = HttpClient(OkHttp) {
            ocspVerification {
                checkRevocation = true
                extractScts = true
                includeNonce = false
                failOnError = true
                cache {
                    inMemory = true
                    disk = false
                }
            }
        }
        assertNotNull(client)
        client.close()
    }

    @Test
    fun `CT plugin and standalone OCSP can coexist`() {
        val client = HttpClient(OkHttp) {
            install(CertificateTransparency) {
                +"*"
                failOnError = false
                ocspFallback {
                    enabled = true
                }
            }
            ocspVerification {
                checkRevocation = true
            }
        }
        assertNotNull(client)
        client.close()
    }
}
