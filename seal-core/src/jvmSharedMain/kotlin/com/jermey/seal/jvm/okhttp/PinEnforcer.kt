package com.jermey.seal.jvm.okhttp

import com.jermey.seal.core.pinning.CertificatePinVerifier
import com.jermey.seal.core.pinning.PinningResult
import com.jermey.seal.jvm.trust.validatedChain
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import java.io.InterruptedIOException
import java.security.cert.Certificate
import java.security.cert.X509Certificate
import java.util.Collections
import java.util.WeakHashMap
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/**
 * Connects pin checks to OkHttp, which has no single hook that covers everything: network interceptors don't run for
 * WebSockets, and the hostname verifier doesn't run when a connection is reused.
 */
internal class PinEnforcer(
    private val verifier: CertificatePinVerifier,
    private val trustManager: X509TrustManager?,
    private val appHostnameVerifier: HostnameVerifier,
) {
    /** Hosts checked during the handshake whose first request hasn't been sent, so that it isn't checked twice. */
    private val justChecked = Collections.synchronizedMap(WeakHashMap<SSLSession, String>())

    /** Runs once for each new TLS connection, after the system accepted its certificates. */
    val handshakeCheck = HostnameVerifier { host, session ->
        appHostnameVerifier.verify(host, session).also { accepted ->
            if (accepted) {
                // The session holds whatever the server sent, so the validated chain has to be worked out from it.
                check(host) { validatedChain(trustManager, session.peerCertificates.filterIsInstance<X509Certificate>(), host) }
                justChecked[session] = host
            }
        }
    }

    /** Runs before each request, except for WebSockets. */
    val requestCheck = Interceptor { chain ->
        val host = chain.request().url.host
        val connection = chain.connection()
        val session = (connection?.socket() as? SSLSocket)?.session
        if (session == null || justChecked.remove(session) != host) {
            // OkHttp has already reduced these to the validated chain. Unencrypted connections have none.
            check(host) { connection?.handshake()?.peerCertificates.orEmpty() }
        }
        chain.proceed(chain.request())
    }

    /** Covers the only kind of connection that reaches neither of the other checks. */
    val unencryptedWebSocketCheck = Interceptor { chain ->
        val request = chain.request()
        if (!request.isHttps && request.header("Upgrade").equals("websocket", ignoreCase = true)) {
            check(request.url.host) { emptyList() }
        }
        chain.proceed(request)
    }

    private fun check(host: String, chain: () -> List<Certificate>) {
        val result = try {
            runBlocking { verifier.verify(host, chain().map { it.encoded }) }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw InterruptedIOException("Interrupted while checking certificate pins").apply { initCause(e) }
        }
        if (verifier.shouldBlock(result)) {
            throw SSLPeerUnverifiedException("Certificate pinning refused the connection to $host: ${describe(result)}")
        }
    }

    private fun describe(result: PinningResult): String = when (result) {
        is PinningResult.Failure.Mismatch -> "no pin matches the server's keys ${result.chainPins}"
        PinningResult.Failure.NoPins -> "no pins are available yet"
        PinningResult.Failure.HostNotInPins -> "the published pins don't list this host"
        is PinningResult.Failure.UnreadableChain -> "it has no valid certificate chain, or isn't encrypted"
        is PinningResult.Success -> "allowed"
    }
}
