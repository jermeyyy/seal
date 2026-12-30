package com.jermey.seal.ktor

import com.jermey.seal.core.config.CTConfigurationBuilder
import io.ktor.client.plugins.api.ClientPlugin
import io.ktor.client.plugins.api.createClientPlugin

/**
 * Does nothing. Installing this plugin never added any Certificate Transparency checks, so using it is a compile error.
 *
 * Ktor plugins can't see the server's certificates, so Seal has to be set up on the engine. Call
 * `certificateTransparency {}` in the client configuration instead of `install(CertificateTransparency) {}`. It takes
 * the same options:
 *
 * ```kotlin
 * // Android and JVM desktop. On iOS, use HttpClient(Darwin).
 * val client = HttpClient(OkHttp) {
 *     certificateTransparency {
 *         +"*.example.com"
 *         -"internal.example.com"
 *         failOnError = false
 *     }
 * }
 * ```
 *
 * It is available for the OkHttp engine on Android and JVM desktop, and for the Darwin engine on iOS, so call it from
 * platform source sets and not from common code. In the browser, remove the call: the browser makes its own checks.
 */
@Deprecated(
    message = "install(CertificateTransparency) never checked anything. Use certificateTransparency { } inside " +
        "HttpClient(OkHttp) { } on Android and JVM, or HttpClient(Darwin) { } on iOS, from platform code. " +
        "In the browser, remove the call: the browser makes its own checks.",
    level = DeprecationLevel.ERROR,
)
public val CertificateTransparency: ClientPlugin<CTConfigurationBuilder> = createClientPlugin(
    "CertificateTransparency",
    ::CTConfigurationBuilder,
) {}
