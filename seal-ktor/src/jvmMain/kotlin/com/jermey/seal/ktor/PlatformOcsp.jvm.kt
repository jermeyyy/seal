package com.jermey.seal.ktor

import com.jermey.seal.core.config.OcspConfiguration
import com.jermey.seal.core.config.OcspConfigurationBuilder
import com.jermey.seal.jvm.ocsp.installOcsp
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttpConfig
import io.ktor.client.plugins.api.ClientPluginBuilder

internal actual fun installPlatformOcsp(
    pluginInstance: ClientPluginBuilder<OcspConfigurationBuilder>,
    config: OcspConfiguration,
) {
    // On JVM desktop, OCSP verification is handled at the OkHttp engine level
}

/**
 * Install standalone OCSP verification for a Ktor HttpClient using the OkHttp engine on JVM desktop.
 */
public fun HttpClientConfig<OkHttpConfig>.ocspVerification(
    block: OcspConfigurationBuilder.() -> Unit = {},
) {
    engine {
        config {
            installOcsp(block)
        }
    }
}
