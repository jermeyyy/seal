package com.jermey.seal.ktor

import com.jermey.seal.core.config.CTConfiguration
import com.jermey.seal.core.config.CTConfigurationBuilder
import com.jermey.seal.core.config.ctConfiguration
import com.jermey.seal.ios.IosCertificateTransparencyVerifier
import com.jermey.seal.ios.urlsession.UrlSessionCtHelper
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.darwin.DarwinClientEngineConfig
import io.ktor.client.plugins.api.ClientPluginBuilder
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UnsafeNumber
import kotlinx.cinterop.convert

internal actual fun installPlatformCt(
    pluginInstance: ClientPluginBuilder<CTConfigurationBuilder>,
    config: CTConfiguration,
) {
    // On iOS, CT verification is handled at the Darwin engine level via
    // handleChallenge for server trust evaluation.
    // Ktor's abstraction layer does not expose SecTrust objects through plugin hooks.
    //
    // Use the certificateTransparency {} extension on HttpClientConfig<DarwinClientEngineConfig>
    // for automatic Darwin engine integration.
}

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
 * @param block DSL configuration block for CT settings.
 */
@OptIn(ExperimentalForeignApi::class, UnsafeNumber::class)
public fun HttpClientConfig<DarwinClientEngineConfig>.certificateTransparency(
    block: CTConfigurationBuilder.() -> Unit = {},
) {
    val config = ctConfiguration(block)
    val verifier = IosCertificateTransparencyVerifier(config)

    val helper = UrlSessionCtHelper(config, verifier)

    engine {
        handleChallenge { _, _, challenge, completionHandler ->
            val (disposition, credential) = helper.handleServerTrustChallenge(challenge)
            completionHandler(disposition.convert(), credential)
        }
    }
}
