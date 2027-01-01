package com.jermey.seal.ktor

import com.jermey.seal.jvm.okhttp.installCertificateTransparency
import com.jermey.seal.core.config.CTConfigurationBuilder
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttpConfig

/**
 * Install Certificate Transparency verification for a Ktor [HttpClient][io.ktor.client.HttpClient]
 * using the OkHttp engine.
 *
 * Configures the OkHttp engine with a Conscrypt SSLSocketFactory that enables CT
 * and a [CertificateTransparencyInterceptor][com.jermey.seal.jvm.okhttp.CertificateTransparencyInterceptor]
 * as a network interceptor, performing CT verification on every HTTPS request.
 *
 * Usage:
 * ```kotlin
 * val client = HttpClient(OkHttp) {
 *     certificateTransparency {
 *         +"*.example.com"
 *         -"internal.example.com"
 *         failOnError = false
 *     }
 * }
 * ```
 *
 * Call [ConscryptInitializer.initialize][com.jermey.seal.jvm.ConscryptInitializer.initialize] before you create the
 * client. Without it, only SCTs embedded in the certificate are checked. This replaces an `sslSocketFactory` set before
 * it. WebSockets aren't checked.
 *
 * @param block DSL configuration block for CT settings.
 */
public fun HttpClientConfig<OkHttpConfig>.certificateTransparency(
    block: CTConfigurationBuilder.() -> Unit = {},
) {
    engine {
        config {
            installCertificateTransparency(block)
        }
    }
}
