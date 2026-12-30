package com.jermey.seal.ktor

import com.jermey.seal.core.config.CTConfigurationBuilder
import com.jermey.seal.core.config.ctConfiguration
import com.jermey.seal.ios.IosCertificateTransparencyVerifier
import com.jermey.seal.ios.urlsession.UrlSessionCtHelper
import com.jermey.seal.ios.urlsession.UrlSessionTrustHandler
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.darwin.DarwinClientEngineConfig

/**
 * Install Certificate Transparency verification for a Ktor [HttpClient][io.ktor.client.HttpClient]
 * using the Darwin engine.
 *
 * Configures the Darwin engine's challenge handler to intercept server trust challenges
 * and verify CT compliance using [IosCertificateTransparencyVerifier].
 *
 * Usage:
 * ```kotlin
 * val client = HttpClient(Darwin) {
 *     certificateTransparency {
 *         +"*.example.com"
 *         -"internal.example.com"
 *         failOnError = false
 *     }
 * }
 * ```
 *
 * Works together with [certificatePinning], in any order. An engine `handleChallenge` set before this call runs after
 * Seal's checks. One set later replaces them.
 *
 * @param block DSL configuration block for CT settings.
 */
public fun HttpClientConfig<DarwinClientEngineConfig>.certificateTransparency(
    block: CTConfigurationBuilder.() -> Unit = {},
) {
    val config = ctConfiguration(block)
    val verifier = IosCertificateTransparencyVerifier(config)

    val helper = UrlSessionCtHelper(config, verifier)

    engine { addTrustHandler(UrlSessionTrustHandler(ctHelper = helper)) }
}
