package com.jermey.seal.jvm.okhttp

import com.jermey.seal.core.config.CTConfigurationBuilder
import com.jermey.seal.core.model.Origin
import com.jermey.seal.core.model.VerificationResult
import com.jermey.seal.jvm.ConscryptInitializer
import com.jermey.seal.jvm.conscrypt.ConscryptSctExtractor
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.conscrypt.Conscrypt
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Checks that SCTs sent by a server reach Seal over a real TLS connection.
 *
 * Seal asks Conscrypt for SCTs through private members, which a Conscrypt or OkHttp update can break
 * without a compile error. The server is a local Conscrypt socket that sends an SCT list in the TLS
 * extension and a stapled OCSP response.
 */
class ConscryptSctDeliveryTest {

    private val logId = ByteArray(32) { it.toByte() }
    private val sctList = sctList(logId)
    private val ocspResponse = byteArrayOf(0x30, 0x03, 0x0a, 0x01, 0x00)

    private val certificate = HeldCertificate.Builder()
        .addSubjectAlternativeName("localhost")
        .build()
    private val serverCertificates = HandshakeCertificates.Builder().heldCertificate(certificate).build()
    private val clientCertificates = HandshakeCertificates.Builder()
        .addTrustedCertificate(certificate.certificate)
        .build()

    private lateinit var serverSocket: ServerSocket

    @BeforeTest
    fun startServer() {
        ConscryptInitializer.initialize()
        check(ConscryptInitializer.isAvailable) { "Conscrypt must load for this test" }
        val context = SSLContext.getInstance("TLS", Conscrypt.newProvider())
        context.init(arrayOf(serverCertificates.keyManager), null, null)
        serverSocket = ServerSocket(0, 1, InetAddress.getByName("localhost"))
        thread(isDaemon = true) {
            runCatching {
                while (true) serverSocket.accept().use { respond(context, it) }
            }
        }
    }

    @AfterTest
    fun stopServer() {
        serverSocket.close()
    }

    @Test
    fun `TLS extension SCTs reach the network interceptor`() {
        val extractor = ConscryptSctExtractor()

        val scts = withConnectionSocket { socket ->
            assertContentEquals(sctList, extractor.getRawTlsSctData(socket))
            extractor.extractTlsExtensionScts(socket)
        }

        assertEquals(1, scts.size)
        assertEquals(Origin.TLS_EXTENSION, scts.single().origin)
        assertContentEquals(logId, scts.single().logId.keyId)
    }

    @Test
    fun `stapled OCSP response reaches the network interceptor`() {
        val received = withConnectionSocket { ConscryptSctExtractor().getRawOcspResponseData(it) }

        assertContentEquals(ocspResponse, received)
    }

    @Test
    fun `debugLogger from the configuration receives verification messages`() {
        val messages = mutableListOf<String>()

        requestWithCtCheck { debugLogger = { messages += it } }

        assertTrue(messages.any { it == "Found 1 TLS extension SCTs" }, "$messages")
    }

    @Test
    fun `nothing is printed without a debugLogger`() {
        val printed = ByteArrayOutputStream()
        val original = System.out
        System.setOut(PrintStream(printed, true))
        try {
            requestWithCtCheck {}
        } finally {
            System.setOut(original)
        }

        assertEquals("", printed.toString())
    }

    /** Sends a request that Seal checks, and fails if the check did not run. */
    private fun requestWithCtCheck(configure: CTConfigurationBuilder.() -> Unit) {
        var result: VerificationResult? = null
        val context = SSLContext.getInstance("TLS", Conscrypt.newProvider())
        context.init(null, arrayOf(clientCertificates.trustManager), null)
        val client = OkHttpClient.Builder()
            .sslSocketFactory(ConscryptCtSocketFactory(context.socketFactory), clientCertificates.trustManager)
            .callTimeout(10, TimeUnit.SECONDS)
            .addNetworkInterceptor(
                certificateTransparencyInterceptor {
                    logger = { _, checked -> result = checked }
                    configure()
                },
            )
            .build()
        val request = Request.Builder().url("https://localhost:${serverSocket.localPort}/").build()
        client.newCall(request).execute().use { assertEquals(200, it.code) }
        assertIs<VerificationResult.Failure>(result)
    }

    /** Runs [block] on the TLS socket that OkHttp exposes to network interceptors. */
    private fun <T> withConnectionSocket(block: (SSLSocket) -> T): T {
        var result: Result<T>? = null
        val context = SSLContext.getInstance("TLS", Conscrypt.newProvider())
        context.init(null, arrayOf(clientCertificates.trustManager), null)
        val client = OkHttpClient.Builder()
            .sslSocketFactory(ConscryptCtSocketFactory(context.socketFactory), clientCertificates.trustManager)
            .callTimeout(10, TimeUnit.SECONDS)
            .addNetworkInterceptor(
                Interceptor { chain ->
                    val response = chain.proceed(chain.request())
                    result = runCatching { block(chain.connection()!!.socket() as SSLSocket) }
                    response
                },
            )
            .build()
        val request = Request.Builder().url("https://localhost:${serverSocket.localPort}/").build()
        client.newCall(request).execute().use { assertEquals(200, it.code) }
        return checkNotNull(result) { "The network interceptor did not run" }.getOrThrow()
    }

    private fun respond(context: SSLContext, socket: Socket) {
        val tls = context.socketFactory.createSocket(socket, "localhost", socket.port, true) as SSLSocket
        tls.useClientMode = false
        val parameters = tls.conscryptParameters()
        parameters.call("setSCTExtension", sctList)
        parameters.call("setOCSPResponse", ocspResponse)
        val reader = tls.inputStream.bufferedReader()
        while (!reader.readLine().isNullOrEmpty()) Unit
        tls.outputStream.write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".encodeToByteArray())
        tls.outputStream.flush()
    }

    private fun SSLSocket.conscryptParameters(): Any = readField("engine").readField("sslParameters")

    private fun Any.readField(name: String): Any =
        generateSequence<Class<*>>(javaClass) { it.superclass }
            .flatMap { it.declaredFields.asSequence() }
            .first { it.name == name }
            .apply { isAccessible = true }
            .get(this)

    private fun Any.call(name: String, value: ByteArray) {
        javaClass.getDeclaredMethod(name, ByteArray::class.java)
            .apply { isAccessible = true }
            .invoke(this, value)
    }

    /** One v1 SCT with a dummy signature, in the TLS list encoding from RFC 6962 section 3.3. */
    private fun sctList(logId: ByteArray): ByteArray {
        val timestamp = ByteArray(8)
        val extensions = byteArrayOf(0, 0)
        val signature = byteArrayOf(4, 3, 0, 4, 1, 2, 3, 4)
        val sct = byteArrayOf(0) + logId + timestamp + extensions + signature
        val entry = byteArrayOf(0, sct.size.toByte()) + sct
        return byteArrayOf(0, entry.size.toByte()) + entry
    }
}
