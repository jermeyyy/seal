package com.jermey.seal.ktor

import com.jermey.seal.core.pinning.CertificatePinVerifier
import com.jermey.seal.core.pinning.PinningConfigurationBuilder
import com.jermey.seal.core.pinning.pinningConfiguration
import com.jermey.seal.jvm.okhttp.installCertificatePinning
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttpConfig

/**
 * Pins the hosts selected in [block], and refuses their connections before any request is sent if no pin matches.
 *
 * ```kotlin
 * val client = HttpClient(OkHttp) {
 *     certificatePinning {
 *         +"api.example.com"
 *         pinServer = "https://pins.example.com/seal-pins.json"
 *         signingKey = "MFkwEwYHKoZIzj0C..."
 *     }
 * }
 * ```
 *
 * Works together with [certificateTransparency]. If you change the engine's `sslSocketFactory` or `hostnameVerifier`
 * yourself, do it before this call. `downloadPins` needs another client, without this pinning.
 *
 * @see installCertificatePinning
 */
public fun HttpClientConfig<OkHttpConfig>.certificatePinning(block: PinningConfigurationBuilder.() -> Unit) {
    certificatePinning(CertificatePinVerifier(pinningConfiguration(block)))
}

/** Like the overload with a builder block, for clients that share one [verifier] and so its downloaded pins. */
public fun HttpClientConfig<OkHttpConfig>.certificatePinning(verifier: CertificatePinVerifier) {
    engine {
        // Ktor runs this block for each OkHttp client that it builds, so the verifier must come from outside.
        config { installCertificatePinning(verifier) }
    }
}
