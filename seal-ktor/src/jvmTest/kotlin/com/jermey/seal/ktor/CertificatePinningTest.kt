package com.jermey.seal.ktor

import com.jermey.seal.core.pinning.HostPins
import com.jermey.seal.core.pinning.PinSet
import com.jermey.seal.core.pinning.PinningConfigurationBuilder
import com.jermey.seal.core.pinning.SignedPins
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.engine.okhttp.OkHttpConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.runBlocking
import okhttp3.CertificatePinner
import okhttp3.Dns
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.net.InetAddress
import java.net.Proxy
import java.security.KeyPairGenerator
import java.security.Signature
import javax.net.ssl.SSLPeerUnverifiedException
import kotlin.io.encoding.Base64
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Runs Ktor's OkHttp engine against a real TLS server. The rules themselves are tested in seal-core. */
class CertificatePinningTest {
    private val serverKey = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
    private val otherKey = HeldCertificate.Builder().build()
    private val signingKey = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
    private val server = MockWebServer()
    private var downloads = 0

    @BeforeTest
    fun start() {
        val certificates = HandshakeCertificates.Builder().heldCertificate(serverKey).build()
        server.useHttps(certificates.sslSocketFactory(), false)
        server.start()
    }

    @AfterTest
    fun stop() = server.shutdown()

    /**
     * The server listens on one address. If localhost also has an IPv6 one, OkHttp tries that first and reports its
     * refused connection instead of the pin mismatch.
     */
    private val serverAddressOnly = object : Dns {
        override fun lookup(hostname: String) = listOf(InetAddress.getByName("localhost"))
    }

    private fun client(more: HttpClientConfig<OkHttpConfig>.() -> Unit): HttpClient {
        val trust = HandshakeCertificates.Builder().addTrustedCertificate(serverKey.certificate).build()
        return HttpClient(OkHttp) {
            engine {
                config {
                    proxy(Proxy.NO_PROXY).sslSocketFactory(trust.sslSocketFactory(), trust.trustManager)
                    dns(serverAddressOnly)
                }
            }
            more()
        }
    }

    private fun PinningConfigurationBuilder.pinTo(key: HeldCertificate) {
        +"localhost"
        signingKey = Base64.encode(this@CertificatePinningTest.signingKey.public.encoded)
        downloadPins {
            downloads++
            val payload = byteArrayOf(1)
            SignedPins(payload, Signature.getInstance("SHA256withECDSA").run {
                initSign(this@CertificatePinningTest.signingKey.private)
                update(payload)
                sign()
            })
        }
        parsePins {
            val next = HeldCertificate.Builder().build()
            PinSet(1, listOf(HostPins("localhost", listOf(pin(key)), listOf(pin(next)))))
        }
    }

    private fun pin(key: HeldCertificate) = CertificatePinner.pin(key.certificate)

    @Test
    fun refusesAMismatchForRequestsAndWebSockets() = runBlocking {
        client {
            install(WebSockets)
            certificatePinning { pinTo(otherKey) }
        }.use { client ->
            server.enqueue(MockResponse())
            assertFailsWith<SSLPeerUnverifiedException> { client.get(server.url("/").toString()) }
            assertFailsWith<SSLPeerUnverifiedException> { client.webSocket("wss://localhost:${server.port}/") {} }
            assertEquals(0, server.requestCount)
        }
    }

    /** Ktor builds an OkHttp client for each set of timeouts. */
    @Test
    fun keepsItsPinsWhenTimeoutsDiffer() = runBlocking {
        client {
            install(HttpTimeout)
            certificatePinning { pinTo(serverKey) }
        }.use { client ->
            for (timeout in listOf(5_000L, 6_000L)) {
                server.enqueue(MockResponse().setBody("ok"))
                val response = client.get(server.url("/").toString()) { timeout { connectTimeoutMillis = timeout } }
                assertEquals("ok", response.bodyAsText())
            }
            assertEquals(1, downloads)
        }
    }
}
