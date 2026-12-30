package com.jermey.seal.demo.pinning

import com.jermey.seal.core.pinning.PinningConfigurationBuilder
import com.jermey.seal.ktor.certificatePinning
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp

actual fun createPinnedHttpClient(configure: PinningConfigurationBuilder.() -> Unit): HttpClient? =
    HttpClient(OkHttp) { certificatePinning(configure) }
