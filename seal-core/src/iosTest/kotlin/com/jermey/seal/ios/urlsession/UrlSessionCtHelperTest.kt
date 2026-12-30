package com.jermey.seal.ios.urlsession

import com.jermey.seal.core.model.VerificationResult
import platform.Foundation.NSURLSessionAuthChallengeCancelAuthenticationChallenge
import platform.Foundation.NSURLSessionAuthChallengePerformDefaultHandling
import kotlin.test.Test
import kotlin.test.assertEquals

class UrlSessionCtHelperTest {

    @Test
    fun successLeavesTrustEvaluationToTheSystem() {
        val successes = listOf(
            VerificationResult.Success.Trusted(emptyList()),
            VerificationResult.Success.DisabledForHost,
        )
        for (result in successes) {
            for (failOnError in listOf(true, false)) {
                assertEquals(
                    NSURLSessionAuthChallengePerformDefaultHandling,
                    dispositionFor(result, failOnError),
                )
            }
        }
    }

    @Test
    fun failureCancelsWhenFailOnErrorIsSet() {
        assertEquals(
            NSURLSessionAuthChallengeCancelAuthenticationChallenge,
            dispositionFor(VerificationResult.Failure.NoScts, failOnError = true),
        )
    }

    @Test
    fun failureLeavesTrustEvaluationToTheSystemWhenFailOpen() {
        assertEquals(
            NSURLSessionAuthChallengePerformDefaultHandling,
            dispositionFor(VerificationResult.Failure.NoScts, failOnError = false),
        )
    }
}
