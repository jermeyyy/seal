@file:OptIn(ExperimentalForeignApi::class)

package com.jermey.seal.ios.urlsession

import com.jermey.seal.core.pinning.CertificatePinVerifier
import com.jermey.seal.core.pinning.PinningResult
import com.jermey.seal.core.pinning.pinFilePayload
import com.jermey.seal.core.pinning.pinnedTestVerifier
import com.jermey.seal.core.pinning.signed
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSURLSessionAuthChallengeCancelAuthenticationChallenge
import platform.Foundation.NSURLSessionAuthChallengePerformDefaultHandling
import kotlin.test.Test
import kotlin.test.assertEquals

/** Real certificates need a booted simulator, so these tests cover only what doesn't. */
class UrlSessionTrustHandlerTest {
    private val logged = mutableListOf<PinningResult>()

    private fun verifier(reportOnly: Boolean = false): CertificatePinVerifier = pinnedTestVerifier {
        downloadPins { signed(pinFilePayload()) }
        this.reportOnly = reportOnly
        logger = { _, result -> logged += result }
    }

    @Test
    fun refusesAPinnedHostWithoutServerTrust() = runTest {
        val handler = UrlSessionTrustHandler(verifier())
        assertEquals(NSURLSessionAuthChallengeCancelAuthenticationChallenge, handler.check(null, "api.example.com"))
        assertEquals<List<PinningResult>>(listOf(PinningResult.Failure.UnreadableChain(null)), logged)
    }

    @Test
    fun leavesAcceptedConnectionsToTheSystem() = runTest {
        val default = NSURLSessionAuthChallengePerformDefaultHandling
        assertEquals(default, UrlSessionTrustHandler(verifier()).check(null, "example.org"))
        assertEquals(default, UrlSessionTrustHandler(verifier(reportOnly = true)).check(null, "api.example.com"))
        assertEquals(default, UrlSessionTrustHandler().check(null, "api.example.com"))
    }
}
