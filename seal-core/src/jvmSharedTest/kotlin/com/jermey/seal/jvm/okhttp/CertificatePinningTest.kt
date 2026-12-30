package com.jermey.seal.jvm.okhttp

import com.jermey.seal.core.crypto.createCryptoVerifier
import com.jermey.seal.core.pinning.CertificatePinVerifier
import com.jermey.seal.core.pinning.HostPins
import com.jermey.seal.core.pinning.MutableClock
import com.jermey.seal.core.pinning.PinSet
import com.jermey.seal.core.pinning.PinningConfigurationBuilder
import com.jermey.seal.core.pinning.PinningResult
import com.jermey.seal.core.pinning.SignedPins
import com.jermey.seal.core.pinning.pinningConfiguration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import okhttp3.CertificatePinner
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.conscrypt.Conscrypt
import java.net.InetAddress
import java.net.Proxy
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.cert.X509Certificate
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.io.encoding.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

private const val HOST = "api.example.com"
private const val OTHER_HOST = "www.example.com"

/** Runs OkHttp against a real TLS server. */
class CertificatePinningTest {
    private val root = HeldCertificate.Builder().certificateAuthority(1).commonName("root").build()
    private val intermediate =
        HeldCertificate.Builder().certificateAuthority(0).commonName("intermediate").signedBy(root).build()
    private val leaf = HeldCertificate.Builder().signedBy(intermediate)
        .addSubjectAlternativeName(HOST).addSubjectAlternativeName(OTHER_HOST).build()
    private val stranger = HeldCertificate.Builder().certificateAuthority(0).commonName("stranger").build()

    private val signingKey = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
    private val clock = MutableClock()
    private val logged = mutableListOf<Pair<String, PinningResult>>()
    private var pins = PinSet(1, listOf(pinned(HOST, leaf)))
    private var downloads = 0

    private val server = MockWebServer()
    private val clients = mutableListOf<OkHttpClient>()

    @AfterTest
    fun stop() {
        clients.forEach {
            it.dispatcher.executorService.shutdown()
            it.connectionPool.evictAll()
        }
        server.shutdown()
    }

    private fun pinned(host: String, certificate: HeldCertificate, enforce: Boolean = true) = HostPins(
        host = host,
        current = setOf(CertificatePinner.pin(certificate.certificate)),
        next = setOf(CertificatePinner.pin(HeldCertificate.Builder().build().certificate)),
        enforce = enforce,
    )

    private fun startServer(vararg chain: X509Certificate = arrayOf(leaf.certificate, intermediate.certificate)) {
        // JKS, because PKCS12 refuses the malformed chains that an attacker could send.
        val keyStore = KeyStore.getInstance("JKS").apply {
            load(null, null)
            setKeyEntry("server", leaf.keyPair.private, charArrayOf(), chain)
        }
        val keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            .apply { init(keyStore, charArrayOf()) }.keyManagers
        val context = SSLContext.getInstance("TLS").apply { init(keyManagers, null, null) }
        server.useHttps(context.socketFactory, false)
        server.start()
    }

    private fun baseClient(vararg trusted: HeldCertificate = arrayOf(root)): OkHttpClient.Builder {
        val certificates = HandshakeCertificates.Builder()
            .apply { trusted.forEach { addTrustedCertificate(it.certificate) } }.build()
        return OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .dns(object : Dns {
                override fun lookup(hostname: String) = listOf(InetAddress.getByName("localhost"))
            })
            .sslSocketFactory(certificates.sslSocketFactory(), certificates.trustManager)
    }

    private fun PinningConfigurationBuilder.testSettings() {
        +HOST
        signingKey = Base64.encode(this@CertificatePinningTest.signingKey.public.encoded)
        downloadPins {
            downloads++
            val payload = pins.sequence.toString().encodeToByteArray()
            SignedPins(payload, Signature.getInstance("SHA256withECDSA").run {
                initSign(this@CertificatePinningTest.signingKey.private)
                update(payload)
                sign()
            })
        }
        parsePins { pins }
        logger = { host, result -> synchronized(logged) { logged += host to result } }
    }

    private fun OkHttpClient.Builder.pinnedClient(configure: PinningConfigurationBuilder.() -> Unit = {}): OkHttpClient {
        val verifier = CertificatePinVerifier(
            configuration = pinningConfiguration { testSettings(); configure() },
            crypto = createCryptoVerifier(),
            clock = clock,
            scope = CoroutineScope(Dispatchers.Unconfined),
        )
        return installCertificatePinning(verifier).build().also { clients += it }
    }

    private fun OkHttpClient.get(host: String = HOST, scheme: String = "https"): String =
        newCall(Request.Builder().url("$scheme://$host:${server.port}/").build()).execute().use { it.body!!.string() }

    /** Completes once the WebSocket is open, or with the failure. */
    private fun OkHttpClient.openWebSocket(scheme: String = "https"): Result<Unit> {
        val opened = CompletableFuture<Unit>()
        val request = Request.Builder().url("$scheme://$HOST:${server.port}/").build()
        val socket = newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                opened.complete(Unit)
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                opened.completeExceptionally(t)
            }
        })
        return runCatching { opened.get(10, TimeUnit.SECONDS) }
            .recoverCatching { throw it.cause ?: it }
            .also { socket.cancel() }
    }

    private fun enqueueWebSocket() =
        server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {}))

    @Test
    fun allowsAPinnedServerAndReportsItOnce() {
        startServer()
        server.enqueue(MockResponse().setBody("ok"))
        assertEquals("ok", baseClient().pinnedClient().get())
        assertEquals(listOf<Pair<String, PinningResult>>(HOST to PinningResult.Success.Matched(1, false)), logged)
    }

    @Test
    fun blocksAMismatchBeforeSendingTheRequest() {
        pins = PinSet(1, listOf(pinned(HOST, stranger)))
        startServer()
        server.enqueue(MockResponse())
        val error = assertFailsWith<SSLPeerUnverifiedException> { baseClient().pinnedClient().get() }
        assertTrue(HOST in error.message!!)
        assertEquals(0, server.requestCount)
        assertIs<PinningResult.Failure.Mismatch>(logged.single().second)
    }

    @Test
    fun matchesARootThatTheServerDoesNotSend() {
        pins = PinSet(1, listOf(pinned(HOST, root)))
        startServer()
        server.enqueue(MockResponse())
        enqueueWebSocket()
        val client = baseClient().pinnedClient()
        client.get()
        client.openWebSocket().getOrThrow()
    }

    @Test
    fun ignoresAPinnedCertificateOutsideTheValidatedChain() {
        pins = PinSet(1, listOf(pinned(HOST, stranger)))
        startServer(leaf.certificate, intermediate.certificate, stranger.certificate)
        server.enqueue(MockResponse())
        val client = baseClient().pinnedClient()
        assertFailsWith<SSLPeerUnverifiedException> { client.get() }
        assertIs<SSLPeerUnverifiedException>(client.openWebSocket().exceptionOrNull())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun opensAWebSocketToAPinnedServer() {
        startServer()
        enqueueWebSocket()
        baseClient().pinnedClient().openWebSocket().getOrThrow()
        assertIs<PinningResult.Success.Matched>(logged.single().second)
    }

    @Test
    fun blocksAWebSocketMismatchBeforeSendingTheRequest() {
        pins = PinSet(1, listOf(pinned(HOST, stranger)))
        startServer()
        enqueueWebSocket()
        assertIs<SSLPeerUnverifiedException>(baseClient().pinnedClient().openWebSocket().exceptionOrNull())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun checksAReusedConnectionAgainstNewPins() {
        startServer()
        repeat(3) { server.enqueue(MockResponse()) }
        val client = baseClient().pinnedClient()
        client.get()
        client.get()
        server.takeRequest()
        assertEquals(1, server.takeRequest().sequenceNumber, "the connection is reused")

        pins = PinSet(2, listOf(pinned(HOST, stranger)))
        clock.time += 2.days
        // This request is checked against the old pins and starts the refresh.
        client.get()
        assertEquals(2, server.takeRequest().sequenceNumber, "the connection is reused")
        assertFailsWith<SSLPeerUnverifiedException> { client.get() }
        assertEquals(3, server.requestCount)
    }

    @Test
    fun checksEachHostThatSharesACertificate() {
        startServer()
        server.enqueue(MockResponse())
        val client = baseClient().pinnedClient { +OTHER_HOST }
        client.get()
        assertFailsWith<SSLPeerUnverifiedException> { client.get(OTHER_HOST) }
        assertEquals(OTHER_HOST to (PinningResult.Failure.HostNotInPins as PinningResult), logged.last())
    }

    @Test
    fun reportOnlyLetsAMismatchThrough() {
        pins = PinSet(1, listOf(pinned(HOST, stranger)))
        startServer()
        server.enqueue(MockResponse().setBody("ok"))
        enqueueWebSocket()
        val client = baseClient().pinnedClient { reportOnly = true }
        assertEquals("ok", client.get())
        assertIs<PinningResult.Failure.Mismatch>(logged.single().second)
        client.openWebSocket().getOrThrow()
    }

    @Test
    fun leavesOtherHostsAlone() {
        startServer()
        server.enqueue(MockResponse())
        baseClient().pinnedClient().get(OTHER_HOST)
        assertEquals(0, downloads)
    }

    @Test
    fun blocksUnencryptedConnectionsToAPinnedHost() {
        server.start()
        server.enqueue(MockResponse())
        val client = baseClient().pinnedClient()
        assertFailsWith<SSLPeerUnverifiedException> { client.get(scheme = "http") }
        assertIs<SSLPeerUnverifiedException>(client.openWebSocket(scheme = "http").exceptionOrNull())
        assertEquals(0, server.requestCount)
    }

    @Test
    fun allowsUnencryptedWebSocketsToOtherHosts() {
        server.start()
        enqueueWebSocket()
        baseClient().pinnedClient { -HOST; +OTHER_HOST }.openWebSocket(scheme = "http").getOrThrow()
    }

    @Test
    fun keepsTheSystemCertificateCheck() {
        startServer()
        val client = baseClient(stranger).pinnedClient()
        assertFailsWith<SSLException> { client.get() }
        assertEquals(0, downloads)
    }

    @Test
    fun keepsTheHostnameCheckOfTheApp() {
        startServer()
        val client = baseClient().hostnameVerifier { _, _ -> false }.pinnedClient()
        assertFailsWith<SSLPeerUnverifiedException> { client.get() }
        assertTrue(logged.isEmpty())
    }

    @Test
    fun doesNotReuseAnUnpinnedClientsConnection() {
        pins = PinSet(1, listOf(pinned(HOST, stranger)))
        startServer()
        repeat(2) { server.enqueue(MockResponse()) }
        val plain = baseClient().build()
        plain.get()
        assertFailsWith<SSLPeerUnverifiedException> { plain.newBuilder().pinnedClient().get() }
        assertEquals(1, server.requestCount)
    }

    /** Android always uses Conscrypt, and so do desktop clients with Certificate Transparency. */
    @Test
    fun worksWithConscrypt() {
        pins = PinSet(1, listOf(pinned(HOST, root)))
        startServer()
        server.enqueue(MockResponse())
        enqueueWebSocket()
        // Java's own trust manager rejects the key type names that Conscrypt sockets pass for TLS 1.3.
        val conscrypt = Conscrypt.newProviderBuilder().provideTrustManager(true).build()
        val trustStore = KeyStore.getInstance("JKS").apply {
            load(null, null)
            setCertificateEntry("root", root.certificate)
        }
        val trustManager = TrustManagerFactory.getInstance("PKIX", conscrypt).apply { init(trustStore) }
            .trustManagers.filterIsInstance<X509TrustManager>().single()
        val context = SSLContext.getInstance("TLS", conscrypt).apply { init(null, arrayOf(trustManager), null) }
        val client = baseClient().sslSocketFactory(context.socketFactory, trustManager).pinnedClient()
        client.get()
        assertIs<PinningResult.Success.Matched>(logged.single().second)
        client.openWebSocket().getOrThrow()

        pins = PinSet(2, listOf(pinned(HOST, stranger)))
        clock.time += 2.days
        enqueueWebSocket()
        client.openWebSocket().getOrThrow()
        assertIs<SSLPeerUnverifiedException>(client.openWebSocket().exceptionOrNull())
        assertFailsWith<SSLPeerUnverifiedException> { client.get() }
    }

    @Test
    fun installsFromTheBuilderDsl() {
        pins = PinSet(1, listOf(pinned(HOST, stranger)))
        startServer()
        val client = baseClient().installCertificatePinning { testSettings() }.build().also { clients += it }
        assertFailsWith<SSLPeerUnverifiedException> { client.get() }
    }
}
