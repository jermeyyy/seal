package com.jermey.seal.jvm.trust

import com.jermey.seal.jvm.chain.CertificateChainCleaner
import com.jermey.seal.jvm.ocsp.OkHttpOcspFetcher
import com.jermey.seal.core.config.CTConfiguration
import com.jermey.seal.core.crypto.createCryptoVerifier
import com.jermey.seal.core.loglist.InMemoryLogListCache
import com.jermey.seal.core.loglist.LogListService
import com.jermey.seal.core.model.VerificationResult
import com.jermey.seal.core.ocsp.CompositeOcspCache
import com.jermey.seal.core.ocsp.InMemoryOcspCache
import com.jermey.seal.core.ocsp.OcspFallbackOrchestrator
import com.jermey.seal.core.ocsp.OcspVerifier
import com.jermey.seal.core.verification.CertificateTransparencyVerifier
import kotlinx.coroutines.runBlocking
import java.net.Socket
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

public class CTTrustManager internal constructor(
    private val delegate: X509TrustManager,
    private val configuration: CTConfiguration,
) : X509ExtendedTrustManager() {

    private val ocspFallbackOrchestrator: OcspFallbackOrchestrator? by lazy {
        val ocspFallbackConfig = configuration.ocspFallback
        if (!ocspFallbackConfig.enabled) return@lazy null

        val ocspConfig = ocspFallbackConfig.ocspConfig
        val memoryCache = if (ocspConfig.cache.inMemory) {
            InMemoryOcspCache(ttl = ocspConfig.cache.ttl)
        } else null
        val cache = CompositeOcspCache(memoryCache = memoryCache, diskCache = null)
        val fetcher = OkHttpOcspFetcher(
            connectTimeout = ocspConfig.activeRequests.connectTimeout,
            readTimeout = ocspConfig.activeRequests.readTimeout,
        )
        val verifierEngine = OcspVerifier(
            config = ocspConfig,
            fetcher = fetcher,
            cache = cache,
            sha1Hash = { bytes -> MessageDigest.getInstance("SHA-1").digest(bytes) },
        )
        OcspFallbackOrchestrator(config = ocspFallbackConfig, verifier = verifierEngine)
    }

    private val verifier: CertificateTransparencyVerifier by lazy {
        val logListService = LogListService(
            networkSource = configuration.logListNetworkDataSource,
            cache = configuration.logListCache ?: InMemoryLogListCache(),
            maxAge = configuration.logListMaxAge,
        )
        CertificateTransparencyVerifier(
            cryptoVerifier = createCryptoVerifier(),
            logListService = logListService,
            policy = configuration.policy,
            ocspFallbackOrchestrator = ocspFallbackOrchestrator,
        )
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) {
        delegate.checkClientTrusted(chain, authType)
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) {
        delegate.checkServerTrusted(chain, authType)
        verifyCertificateTransparency(chain.toList(), host = null)
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String, socket: Socket) {
        if (delegate is X509ExtendedTrustManager) {
            delegate.checkClientTrusted(chain, authType, socket)
        } else {
            delegate.checkClientTrusted(chain, authType)
        }
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String, socket: Socket) {
        if (delegate is X509ExtendedTrustManager) {
            delegate.checkServerTrusted(chain, authType, socket)
        } else {
            delegate.checkServerTrusted(chain, authType)
        }
        val host = (socket as? SSLSocket)?.let { sslSocket ->
            sslSocket.handshakeSession?.peerHost
        }
        verifyCertificateTransparency(chain.toList(), host)
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String, engine: SSLEngine) {
        if (delegate is X509ExtendedTrustManager) {
            delegate.checkClientTrusted(chain, authType, engine)
        } else {
            delegate.checkClientTrusted(chain, authType)
        }
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String, engine: SSLEngine) {
        if (delegate is X509ExtendedTrustManager) {
            delegate.checkServerTrusted(chain, authType, engine)
        } else {
            delegate.checkServerTrusted(chain, authType)
        }
        val host = engine.peerHost
        verifyCertificateTransparency(chain.toList(), host)
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> =
        delegate.acceptedIssuers

    private fun verifyCertificateTransparency(chain: List<X509Certificate>, host: String?) {
        if (host != null && !configuration.hostMatcher.matches(host)) {
            configuration.logger?.invoke(host, VerificationResult.Success.DisabledForHost)
            return
        }
        val cleanedChain = CertificateChainCleaner.clean(chain)
        val derChain = cleanedChain.map { it.encoded }
        val result = runBlocking {
            verifier.verify(certificateChain = derChain)
        }
        host?.let { configuration.logger?.invoke(it, result) }
        if (result is VerificationResult.Failure && configuration.failOnError) {
            throw CertificateException(
                "Certificate Transparency verification failed${host?.let { " for $it" } ?: ""}: $result"
            )
        }
    }
}
