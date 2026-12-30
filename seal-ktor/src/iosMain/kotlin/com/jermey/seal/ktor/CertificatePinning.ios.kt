package com.jermey.seal.ktor

import com.jermey.seal.core.pinning.CertificatePinVerifier
import com.jermey.seal.core.pinning.PinningConfigurationBuilder
import com.jermey.seal.core.pinning.pinningConfiguration
import com.jermey.seal.ios.urlsession.UrlSessionTrustHandler
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.darwin.DarwinClientEngineConfig

/**
 * Pins the hosts selected in [block], and refuses their connections before any request is sent if no pin matches.
 *
 * ```kotlin
 * val client = HttpClient(Darwin) {
 *     certificatePinning {
 *         +"api.example.com"
 *         pinServer = "https://pins.example.com/seal-pins.json"
 *         signingKey = "MFkwEwYHKoZIzj0C..."
 *     }
 * }
 * ```
 *
 * - Works together with [certificateTransparency], in any order.
 * - An engine `handleChallenge` set before this call runs after Seal's checks. One set later replaces them.
 * - Ktor ignores this for a session passed to `usePreconfiguredSession`. Use [UrlSessionTrustHandler] in its delegate.
 * - New pins don't affect connections that are already open.
 * - `downloadPins` needs another client, without this pinning.
 */
public fun HttpClientConfig<DarwinClientEngineConfig>.certificatePinning(block: PinningConfigurationBuilder.() -> Unit) {
    certificatePinning(CertificatePinVerifier(pinningConfiguration(block)))
}

/** Like the overload with a builder block, for clients that share one [verifier] and so its downloaded pins. */
public fun HttpClientConfig<DarwinClientEngineConfig>.certificatePinning(verifier: CertificatePinVerifier) {
    engine { addTrustHandler(UrlSessionTrustHandler(pinVerifier = verifier)) }
}
