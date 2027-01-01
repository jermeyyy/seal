package com.jermey.seal.ios.urlsession

import com.jermey.seal.core.config.CTConfiguration
import com.jermey.seal.core.model.VerificationResult
import com.jermey.seal.ios.IosCertificateTransparencyVerifier
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSURLAuthenticationChallenge
import platform.Foundation.NSURLAuthenticationMethodServerTrust
import platform.Foundation.NSURLCredential
import platform.Foundation.NSURLSessionAuthChallengeDisposition
import platform.Foundation.NSURLSessionAuthChallengePerformDefaultHandling
import platform.Foundation.NSURLSessionAuthChallengeCancelAuthenticationChallenge
import platform.Foundation.serverTrust
import platform.Security.SecTrustRef

/**
 * Answers a URLSession's server trust challenges with Certificate Transparency checks.
 *
 * A connection that passes is handed back to the system, which still does its own certificate checks.
 *
 * To avoid blocking the calling thread, or to add certificate pinning, pass this to [UrlSessionTrustHandler].
 */
@OptIn(ExperimentalForeignApi::class)
public class UrlSessionCtHelper(
    private val configuration: CTConfiguration,
    private val verifier: IosCertificateTransparencyVerifier,
) {
    /** Returns the answer for [challenge]. Blocks the calling thread while it checks. */
    public fun handleServerTrustChallenge(
        challenge: NSURLAuthenticationChallenge,
    ): Pair<NSURLSessionAuthChallengeDisposition, NSURLCredential?> {
        val protectionSpace = challenge.protectionSpace

        if (protectionSpace.authenticationMethod != NSURLAuthenticationMethodServerTrust) {
            return NSURLSessionAuthChallengePerformDefaultHandling to null
        }

        return runBlocking { check(protectionSpace.serverTrust, protectionSpace.host) } to null
    }

    internal suspend fun check(serverTrust: SecTrustRef?, host: String): NSURLSessionAuthChallengeDisposition =
        when {
            serverTrust != null -> dispositionFor(verifier.verify(serverTrust, host), configuration.failOnError)
            configuration.failOnError -> NSURLSessionAuthChallengeCancelAuthenticationChallenge
            else -> NSURLSessionAuthChallengePerformDefaultHandling
        }
}

/**
 * Maps a CT result to a challenge disposition.
 *
 * CT is an additional check and never replaces certificate validation, so a connection that
 * may proceed is handed back to the system, which evaluates the server trust itself.
 * Answering with a credential for the unevaluated trust would skip that evaluation.
 */
internal fun dispositionFor(
    result: VerificationResult,
    failOnError: Boolean,
): NSURLSessionAuthChallengeDisposition =
    if (result is VerificationResult.Failure && failOnError) {
        NSURLSessionAuthChallengeCancelAuthenticationChallenge
    } else {
        NSURLSessionAuthChallengePerformDefaultHandling
    }
