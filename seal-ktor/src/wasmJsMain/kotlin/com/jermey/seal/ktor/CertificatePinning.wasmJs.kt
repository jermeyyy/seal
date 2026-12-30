package com.jermey.seal.ktor

import com.jermey.seal.core.pinning.PinningConfigurationBuilder
import io.ktor.client.HttpClientConfig

/** Not possible in a browser, so using it is a compile error. */
@Suppress("UnusedReceiverParameter", "UNUSED_PARAMETER")
@Deprecated(
    message = "Browsers don't show certificates to web code, so Seal can't pin them. " +
        "Remove this call to accept that the web app runs without pinning.",
    level = DeprecationLevel.ERROR,
)
public fun HttpClientConfig<*>.certificatePinning(block: PinningConfigurationBuilder.() -> Unit): Nothing =
    throw UnsupportedOperationException("Certificate pinning isn't possible in a browser")
