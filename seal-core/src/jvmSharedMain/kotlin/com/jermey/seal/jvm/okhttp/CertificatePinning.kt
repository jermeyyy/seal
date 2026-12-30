package com.jermey.seal.jvm.okhttp

import com.jermey.seal.core.pinning.CertificatePinVerifier
import com.jermey.seal.core.pinning.PinningConfigurationBuilder
import com.jermey.seal.core.pinning.pinningConfiguration
import okhttp3.OkHttpClient

/**
 * Pins the hosts selected in [block], and refuses their connections before any request is sent if no pin matches.
 *
 * Covers normal requests, WebSockets and reused connections. Unencrypted requests to a pinned host are refused too.
 *
 * - Call this **after** setting `sslSocketFactory` and `hostnameVerifier`, and after [installCertificateTransparency].
 *   A hostname verifier set later replaces the check for WebSockets.
 * - Hosts no longer share an HTTP/2 connection with each other, as with OkHttp's own `CertificatePinner`.
 * - A connection may wait for the first pin download. If `downloadPins` uses OkHttp, give that client its own
 *   `Dispatcher`, or requests that wait for the pins can hold up their download.
 *
 * ```kotlin
 * val client = OkHttpClient.Builder()
 *     .installCertificatePinning {
 *         +"api.example.com"
 *         pinServer = "https://pins.example.com/seal-pins.json"
 *         signingKey = "MFkwEwYHKoZIzj0C..."
 *     }
 *     .build()
 * ```
 */
public fun OkHttpClient.Builder.installCertificatePinning(
    block: PinningConfigurationBuilder.() -> Unit,
): OkHttpClient.Builder = installCertificatePinning(CertificatePinVerifier(pinningConfiguration(block)))

/** Like the overload with a builder block, for clients that share one [verifier] and so its downloaded pins. */
public fun OkHttpClient.Builder.installCertificatePinning(verifier: CertificatePinVerifier): OkHttpClient.Builder {
    // The builder doesn't expose its settings, but a client does.
    val configured = build()
    val enforcer = PinEnforcer(verifier, configured.x509TrustManager, configured.hostnameVerifier)
    return hostnameVerifier(enforcer.handshakeCheck)
        .addInterceptor(enforcer.unencryptedWebSocketCheck)
        .addNetworkInterceptor(enforcer.requestCheck)
}
