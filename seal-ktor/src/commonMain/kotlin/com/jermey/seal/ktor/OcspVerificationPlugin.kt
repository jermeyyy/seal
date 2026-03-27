package com.jermey.seal.ktor

import com.jermey.seal.core.config.OcspConfiguration
import com.jermey.seal.core.config.OcspConfigurationBuilder
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.api.ClientPlugin
import io.ktor.client.plugins.api.ClientPluginBuilder
import io.ktor.client.plugins.api.createClientPlugin

/**
 * Ktor HttpClient plugin for standalone OCSP verification.
 *
 * Usage:
 * ```kotlin
 * val client = HttpClient(OkHttp) {
 *     install(OcspVerification) {
 *         checkRevocation = true
 *         failOnError = false
 *     }
 * }
 * ```
 */
public val OcspVerification: ClientPlugin<OcspConfigurationBuilder> = createClientPlugin(
    "OcspVerification",
    ::OcspConfigurationBuilder,
) {
    pluginConfig.enabled = true
    val config = pluginConfig.build()
    installPlatformOcsp(this, config)
}

/**
 * Install standalone OCSP verification on this HttpClient.
 */
public fun HttpClientConfig<*>.installOcsp(
    block: OcspConfigurationBuilder.() -> Unit = {},
) {
    install(OcspVerification) {
        block()
    }
}
