package com.jermey.seal.jvm.okhttp

import com.jermey.seal.core.config.CTConfigurationBuilder
import com.jermey.seal.core.config.ctConfiguration
import com.jermey.seal.jvm.ConscryptInitializer
import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * Creates a [CertificateTransparencyInterceptor]. Add it with `addNetworkInterceptor`, not `addInterceptor`, which would
 * skip the check.
 *
 * It keeps the client's own `sslSocketFactory`, and so doesn't ask servers for SCTs in the TLS extension: only SCTs
 * embedded in the certificate are checked. To check both, use [installCertificateTransparency].
 */
public fun certificateTransparencyInterceptor(
    block: CTConfigurationBuilder.() -> Unit = {}
): Interceptor {
    val config = ctConfiguration(block)
    return CertificateTransparencyInterceptor(config)
}

/**
 * Checks the SCTs embedded in certificates, and those that servers send in the TLS extension.
 *
 * ```kotlin
 * ConscryptInitializer.initialize() // once, before building the client
 * val client = OkHttpClient.Builder()
 *     .installCertificateTransparency {
 *         +"*.example.com"
 *         logger = { host, result -> println("CT: $host -> $result") }
 *     }
 *     .build()
 * ```
 *
 * - If [ConscryptInitializer] is available, this replaces the client's `sslSocketFactory` with one that uses the system's
 *   trusted certificates. To keep your own, add a [certificateTransparencyInterceptor] instead.
 * - Otherwise, only embedded SCTs are checked.
 * - SCTs inside stapled OCSP responses are not counted yet.
 *
 * See [CertificateTransparencyInterceptor] for when the check runs.
 */
public fun OkHttpClient.Builder.installCertificateTransparency(
    block: CTConfigurationBuilder.() -> Unit = {}
): OkHttpClient.Builder {
    val config = ctConfiguration(block)
    val trustManagerFactory = javax.net.ssl.TrustManagerFactory.getInstance(
        javax.net.ssl.TrustManagerFactory.getDefaultAlgorithm()
    )
    trustManagerFactory.init(null as java.security.KeyStore?)
    val trustManagers = trustManagerFactory.trustManagers
    val x509TrustManager = trustManagers.first { it is javax.net.ssl.X509TrustManager } as javax.net.ssl.X509TrustManager

    if (ConscryptInitializer.isAvailable) {
        val sslContext = javax.net.ssl.SSLContext.getInstance("TLS", org.conscrypt.Conscrypt.newProvider())
        sslContext.init(null, arrayOf(x509TrustManager), null)
        val baseFactory = sslContext.socketFactory
        val ctSocketFactory = ConscryptCtSocketFactory(baseFactory)
        sslSocketFactory(ctSocketFactory, x509TrustManager)
    }

    addNetworkInterceptor(CertificateTransparencyInterceptor(config))
    return this
}
