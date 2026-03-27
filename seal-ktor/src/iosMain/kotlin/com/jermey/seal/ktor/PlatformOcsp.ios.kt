package com.jermey.seal.ktor

import com.jermey.seal.core.config.OcspConfiguration
import com.jermey.seal.core.config.OcspConfigurationBuilder
import io.ktor.client.plugins.api.ClientPluginBuilder

internal actual fun installPlatformOcsp(
    pluginInstance: ClientPluginBuilder<OcspConfigurationBuilder>,
    config: OcspConfiguration,
) {
    // No-op: iOS handles OCSP natively via SecTrust
}
