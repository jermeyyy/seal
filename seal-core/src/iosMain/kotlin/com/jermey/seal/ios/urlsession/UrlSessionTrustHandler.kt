package com.jermey.seal.ios.urlsession

import com.jermey.seal.core.pinning.CertificatePinVerifier
import com.jermey.seal.ios.sectrust.SecTrustCertificateExtractor
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.Foundation.NSURLAuthenticationChallenge
import platform.Foundation.NSURLAuthenticationMethodServerTrust
import platform.Foundation.NSURLCredential
import platform.Foundation.NSURLSessionAuthChallengeCancelAuthenticationChallenge
import platform.Foundation.NSURLSessionAuthChallengeDisposition
import platform.Foundation.NSURLSessionAuthChallengePerformDefaultHandling
import platform.Foundation.serverTrust
import platform.Security.SecTrustEvaluateWithError
import platform.Security.SecTrustRef

/**
 * Answers a URLSession's server trust challenges with every Seal check that the app uses.
 *
 * A session has only one place to answer challenges, so checks that each answer them alone would replace each other.
 * Pinning runs first. A connection that passes is handed back to the system, which still does its own checks.
 *
 * Call [handleChallenge] from `urlSession(_:didReceive:completionHandler:)`:
 * ```swift
 * func urlSession(_ session: URLSession, didReceive challenge: URLAuthenticationChallenge,
 *                 completionHandler: @escaping (URLSession.AuthChallengeDisposition, URLCredential?) -> Void) {
 *     trustHandler.handleChallenge(challenge: challenge, completionHandler: completionHandler)
 * }
 * ```
 *
 * - URLSession asks once for each new connection. New pins don't affect connections that are already open.
 * - Unencrypted requests have no challenge. iOS blocks them unless the app allows them in its Info.plist.
 * - `downloadPins` must not use a session with this handler, or the download waits for itself.
 *
 * @param pinVerifier Pins to enforce, or `null` for no pinning.
 * @param ctHelper Certificate Transparency checks to run, or `null` for none.
 */
@OptIn(ExperimentalForeignApi::class)
public class UrlSessionTrustHandler(
    private val pinVerifier: CertificatePinVerifier? = null,
    private val ctHelper: UrlSessionCtHelper? = null,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val certificates = SecTrustCertificateExtractor()

    /** Answers [challenge] through [completionHandler], on a background thread, without blocking the caller. */
    public fun handleChallenge(
        challenge: NSURLAuthenticationChallenge,
        completionHandler: (NSURLSessionAuthChallengeDisposition, NSURLCredential?) -> Unit,
    ) {
        val space = challenge.protectionSpace
        if (space.authenticationMethod != NSURLAuthenticationMethodServerTrust) {
            completionHandler(NSURLSessionAuthChallengePerformDefaultHandling, null)
            return
        }
        val serverTrust = space.serverTrust
        val host = space.host
        // The challenge owns the trust, and may be gone before the checks below are done.
        serverTrust?.let(::CFRetain)
        scope.launch {
            val disposition = try {
                check(serverTrust, host)
            } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
                // URLSession must always get an answer, and a check that broke down has not passed.
                NSURLSessionAuthChallengeCancelAuthenticationChallenge
            } finally {
                serverTrust?.let(::CFRelease)
            }
            completionHandler(disposition, null)
        }
    }

    internal suspend fun check(serverTrust: SecTrustRef?, host: String): NSURLSessionAuthChallengeDisposition {
        if (pinVerifier != null) {
            val chain = if (pinVerifier.isPinned(host)) validatedChain(serverTrust) else emptyList()
            if (pinVerifier.shouldBlock(pinVerifier.verify(host, chain))) {
                return NSURLSessionAuthChallengeCancelAuthenticationChallenge
            }
        }
        if (ctHelper != null) return ctHelper.check(serverTrust, host)
        return NSURLSessionAuthChallengePerformDefaultHandling
    }

    /** Before the evaluation the trust holds whatever the server sent. After it, the chain that the system accepted. */
    private fun validatedChain(serverTrust: SecTrustRef?): List<ByteArray> =
        if (serverTrust != null && SecTrustEvaluateWithError(serverTrust, null)) {
            certificates.extractCertificates(serverTrust)
        } else {
            emptyList()
        }
}
