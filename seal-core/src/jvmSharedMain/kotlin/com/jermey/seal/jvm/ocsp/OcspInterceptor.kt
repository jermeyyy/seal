package com.jermey.seal.jvm.ocsp

import com.jermey.seal.core.config.OcspConfiguration
import com.jermey.seal.core.model.OcspVerificationResult
import com.jermey.seal.core.ocsp.CompositeOcspCache
import com.jermey.seal.core.ocsp.InMemoryOcspCache
import com.jermey.seal.core.ocsp.OcspVerifier
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Response
import java.security.MessageDigest
import java.util.logging.Logger
import javax.net.ssl.SSLPeerUnverifiedException

internal class OcspInterceptor(
    private val configuration: OcspConfiguration,
) : Interceptor {
    private val logger: Logger = Logger.getLogger("OcspInterceptor")

    private val verifier: OcspVerifier by lazy {
        val memoryCache = if (configuration.cache.inMemory) {
            InMemoryOcspCache(ttl = configuration.cache.ttl)
        } else null
        val cache = CompositeOcspCache(memoryCache = memoryCache, diskCache = null)
        val fetcher = OkHttpOcspFetcher(
            connectTimeout = configuration.activeRequests.connectTimeout,
            readTimeout = configuration.activeRequests.readTimeout,
        )
        OcspVerifier(
            config = configuration,
            fetcher = fetcher,
            cache = cache,
            sha1Hash = { bytes -> MessageDigest.getInstance("SHA-1").digest(bytes) },
        )
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)

        if (!configuration.enabled) return response

        val host = request.url.host
        val connection = chain.connection() ?: return response
        val peerCertificates = connection.handshake()?.peerCertificates ?: return response
        if (peerCertificates.size < 2) return response

        val leafCertDer = peerCertificates[0].encoded
        val issuerCertDer = peerCertificates[1].encoded

        val result = runBlocking {
            verifier.verify(leafCertDer, issuerCertDer)
        }

        when (result) {
            is OcspVerificationResult.Valid -> {
                logger.fine("OCSP verification passed for $host (status=${result.certStatus}, scts=${result.scts.size})")
            }
            is OcspVerificationResult.Revoked -> {
                logger.warning("OCSP: certificate revoked for $host (reason=${result.reason})")
                if (configuration.failOnError) {
                    response.close()
                    throw SSLPeerUnverifiedException("Certificate revoked for $host")
                }
            }
            is OcspVerificationResult.Error -> {
                logger.warning("OCSP verification error for $host: ${result.message}")
                if (configuration.failOnError) {
                    response.close()
                    throw SSLPeerUnverifiedException("OCSP verification failed for $host: ${result.message}")
                }
            }
        }

        return response
    }
}
