package com.jermey.seal.demo.pinning

import com.jermey.seal.core.pinning.PinningConfigurationBuilder
import io.ktor.client.HttpClient

/** Browsers don't show certificates to web code. */
actual fun createPinnedHttpClient(configure: PinningConfigurationBuilder.() -> Unit): HttpClient? = null
