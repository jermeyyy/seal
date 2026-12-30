package com.jermey.seal.core.policy

import com.jermey.seal.core.model.DigitallySigned
import com.jermey.seal.core.model.HashAlgorithm
import com.jermey.seal.core.model.LogId
import com.jermey.seal.core.model.Origin
import com.jermey.seal.core.model.SctVerificationResult
import com.jermey.seal.core.model.SctVersion
import com.jermey.seal.core.model.SignatureAlgorithm
import com.jermey.seal.core.model.SignedCertificateTimestamp
import com.jermey.seal.core.model.VerificationResult
import kotlin.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class PolicyTest {

    // ── helpers ──────────────────────────────────────────────────────────

    private fun sct(index: Int = 0, origin: Origin = Origin.EMBEDDED): SignedCertificateTimestamp =
        SignedCertificateTimestamp(
            version = SctVersion.V1,
            logId = LogId(ByteArray(32) { index.toByte() }),
            timestamp = Instant.fromEpochMilliseconds(1_700_000_000_000L),
            extensions = ByteArray(0),
            signature = DigitallySigned(
                hashAlgorithm = HashAlgorithm.SHA256,
                signatureAlgorithm = SignatureAlgorithm.ECDSA,
                signature = ByteArray(64),
            ),
            origin = origin,
        )

    private fun valid(
        operator: String?,
        index: Int = 0,
        origin: Origin = Origin.EMBEDDED,
    ): SctVerificationResult.Valid = SctVerificationResult.Valid(sct(index, origin), operator)

    private fun invalid(index: Int = 0): SctVerificationResult =
        SctVerificationResult.Invalid.FailedVerification(sct(index))

    // ── Chrome policy tests ─────────────────────────────────────────────

    @Test
    fun chromeNoSctsReturnsFailure() {
        val result = ChromeCtPolicy().evaluate(90, emptyList())
        assertIs<VerificationResult.Failure.NoScts>(result)
    }

    @Test
    fun chromeNoValidSctsReturnsNoScts() {
        // When no SCTs at all, returns NoScts
        val noSctsResult = ChromeCtPolicy().evaluate(90, emptyList())
        assertIs<VerificationResult.Failure.NoScts>(noSctsResult)

        // When SCTs exist but all are invalid, returns LogServersFailed
        val allInvalidResult = ChromeCtPolicy().evaluate(90, listOf(invalid(0), invalid(1)))
        assertIs<VerificationResult.Failure.LogServersFailed>(allInvalidResult)
    }

    @Test
    fun chromeShortCert2ValidSctsWithDiversitySucceeds() {
        val scts = listOf(
            valid("Google Trust Services", 0),
            valid("DigiCert", 1),
        )
        val result = ChromeCtPolicy().evaluate(90, scts)
        assertIs<VerificationResult.Success.Trusted>(result)
        assertEquals(2, result.validScts.size)
    }

    @Test
    fun chromeShortCert1ValidSctTooFew() {
        val scts = listOf(valid("Google Trust Services", 0))
        val result = ChromeCtPolicy().evaluate(90, scts)
        assertIs<VerificationResult.Failure.TooFewSctsTrusted>(result)
        assertEquals(1, result.found)
        assertEquals(2, result.required)
    }

    @Test
    fun chromeLongCert2ValidSctsTooFew() {
        val scts = listOf(
            valid("Google Trust Services", 0),
            valid("DigiCert", 1),
        )
        val result = ChromeCtPolicy().evaluate(365, scts)
        assertIs<VerificationResult.Failure.TooFewSctsTrusted>(result)
        assertEquals(2, result.found)
        assertEquals(3, result.required)
    }

    @Test
    fun chromeLongCert3ValidSctsWithDiversitySucceeds() {
        val scts = listOf(
            valid("Google Trust Services", 0),
            valid("DigiCert", 1),
            valid("Sectigo", 2),
        )
        val result = ChromeCtPolicy().evaluate(365, scts)
        assertIs<VerificationResult.Success.Trusted>(result)
        assertEquals(3, result.validScts.size)
    }

    @Test
    fun chromeSingleOperatorFails() {
        val scts = listOf(
            valid("Google", 0),
            valid("Google", 1),
            valid("Google", 2),
        )
        val result = ChromeCtPolicy().evaluate(365, scts)
        assertIs<VerificationResult.Failure.TooFewDistinctOperators>(result)
        assertEquals(1, result.found)
        assertEquals(2, result.required)
    }

    @Test
    fun chromeDoesNotRequireAGoogleLog() {
        val shortCert = listOf(valid("TrustAsia", 0), valid("Let's Encrypt", 1))
        assertIs<VerificationResult.Success.Trusted>(ChromeCtPolicy().evaluate(90, shortCert))

        val longCert = shortCert + valid("DigiCert", 2)
        assertIs<VerificationResult.Success.Trusted>(ChromeCtPolicy().evaluate(365, longCert))
    }

    @Test
    fun chromeBoundary180DaysRequires2() {
        val scts = listOf(valid("Google", 0), valid("DigiCert", 1))
        assertIs<VerificationResult.Success.Trusted>(ChromeCtPolicy().evaluate(180, scts))
    }

    @Test
    fun chromeBoundary181DaysRequires3() {
        val scts = listOf(valid("Google", 0), valid("DigiCert", 1))
        val result = ChromeCtPolicy().evaluate(181, scts)
        assertIs<VerificationResult.Failure.TooFewSctsTrusted>(result)
        assertEquals(3, result.required)
    }

    @Test
    fun chromeEmbeddedSctsFromTheSameLogCountOnce() {
        val scts = listOf(valid("Google", 0), valid("Google", 0), valid("DigiCert", 1))
        val result = ChromeCtPolicy().evaluate(365, scts)
        assertIs<VerificationResult.Failure.TooFewSctsTrusted>(result)
        assertEquals(2, result.found)
        assertEquals(3, result.required)
    }

    @Test
    fun chromeSctsFromTheHandshakeNeedOnly2ForLongCerts() {
        for (origin in listOf(Origin.TLS_EXTENSION, Origin.OCSP_RESPONSE)) {
            val scts = listOf(valid("Sectigo", 0, origin), valid("DigiCert", 1, origin))
            assertIs<VerificationResult.Success.Trusted>(ChromeCtPolicy().evaluate(365, scts), "$origin")
        }
    }

    @Test
    fun chromeSctsFromTheHandshakeNeed2Operators() {
        val scts = listOf(
            valid("DigiCert", 0, Origin.TLS_EXTENSION),
            valid("DigiCert", 1, Origin.TLS_EXTENSION),
        )
        val result = ChromeCtPolicy().evaluate(90, scts)
        assertIs<VerificationResult.Failure.TooFewDistinctOperators>(result)
        assertEquals(1, result.found)
    }

    @Test
    fun chromeDoesNotCombineEmbeddedAndHandshakeScts() {
        val scts = listOf(valid("Sectigo", 0), valid("DigiCert", 1, Origin.TLS_EXTENSION))
        val result = ChromeCtPolicy().evaluate(90, scts)
        assertIs<VerificationResult.Failure.TooFewSctsTrusted>(result)
        assertEquals(1, result.found)
        assertEquals(2, result.required)
    }

    @Test
    fun chromeHandshakeSctsSatisfyThePolicyWhenEmbeddedSctsDoNot() {
        val scts = listOf(
            valid("Sectigo", 0),
            valid("Sectigo", 1, Origin.TLS_EXTENSION),
            valid("DigiCert", 2, Origin.TLS_EXTENSION),
        )
        assertIs<VerificationResult.Success.Trusted>(ChromeCtPolicy().evaluate(365, scts))
    }

    @Test
    fun chromeMixOfValidAndInvalidCounts() {
        val scts = listOf(
            valid("Google Trust Services", 0),
            invalid(1),
            valid("DigiCert", 2),
        )
        val result = ChromeCtPolicy().evaluate(90, scts)
        assertIs<VerificationResult.Success.Trusted>(result)
        assertEquals(2, result.validScts.size)
    }

    @Test
    fun chromeUnknownOperatorIsNotADistinctOperator() {
        val scts = listOf(valid("Google", 0), valid(null, 1))
        val result = ChromeCtPolicy().evaluate(90, scts)
        assertIs<VerificationResult.Failure.TooFewDistinctOperators>(result)
        assertEquals(1, result.found)
    }

    // ── Apple policy tests ──────────────────────────────────────────────

    @Test
    fun appleNoSctsReturnsFailure() {
        val result = AppleCtPolicy().evaluate(90, emptyList())
        assertIs<VerificationResult.Failure.NoScts>(result)
    }

    @Test
    fun appleNoValidSctsReturnsNoScts() {
        // When no SCTs at all, returns NoScts
        val noSctsResult = AppleCtPolicy().evaluate(90, emptyList())
        assertIs<VerificationResult.Failure.NoScts>(noSctsResult)

        // When SCTs exist but all are invalid, returns LogServersFailed
        val allInvalidResult = AppleCtPolicy().evaluate(90, listOf(invalid(0), invalid(1)))
        assertIs<VerificationResult.Failure.LogServersFailed>(allInvalidResult)
    }

    @Test
    fun appleShortCert2ValidSctsWithDiversitySucceeds() {
        val scts = listOf(
            valid("Operator A", 0),
            valid("Operator B", 1),
        )
        val result = AppleCtPolicy().evaluate(90, scts)
        assertIs<VerificationResult.Success.Trusted>(result)
        assertEquals(2, result.validScts.size)
    }

    @Test
    fun appleShortCert1ValidSctTooFew() {
        val scts = listOf(valid("Operator A", 0))
        val result = AppleCtPolicy().evaluate(90, scts)
        assertIs<VerificationResult.Failure.TooFewSctsTrusted>(result)
        assertEquals(1, result.found)
        assertEquals(2, result.required)
    }

    @Test
    fun appleMediumCert2ValidSctsTooFew() {
        // > 180 days → needs 3
        val scts = listOf(
            valid("Operator A", 0),
            valid("Operator B", 1),
        )
        val result = AppleCtPolicy().evaluate(200, scts)
        assertIs<VerificationResult.Failure.TooFewSctsTrusted>(result)
        assertEquals(2, result.found)
        assertEquals(3, result.required)
    }

    @Test
    fun appleMediumCert3ValidSctsWithDiversitySucceeds() {
        val scts = listOf(
            valid("Operator A", 0),
            valid("Operator B", 1),
            valid("Operator C", 2),
        )
        val result = AppleCtPolicy().evaluate(300, scts)
        assertIs<VerificationResult.Success.Trusted>(result)
        assertEquals(3, result.validScts.size)
    }

    @Test
    fun appleLongCert3ValidSctsWithDiversitySucceeds() {
        val scts = listOf(
            valid("Operator A", 0),
            valid("Operator B", 1),
            valid("Operator A", 2),
        )
        val result = AppleCtPolicy().evaluate(500, scts)
        assertIs<VerificationResult.Success.Trusted>(result)
    }

    @Test
    fun appleSameOperatorFails() {
        val scts = listOf(
            valid("Same Operator", 0),
            valid("Same Operator", 1),
            valid("Same Operator", 2),
        )
        val result = AppleCtPolicy().evaluate(300, scts)
        assertIs<VerificationResult.Failure.TooFewDistinctOperators>(result)
        assertEquals(1, result.found)
        assertEquals(2, result.required)
    }

    @Test
    fun appleNullOperatorsFail() {
        val scts = listOf(
            valid(null, 0),
            valid(null, 1),
            valid(null, 2),
        )
        val result = AppleCtPolicy().evaluate(300, scts)
        assertIs<VerificationResult.Failure.TooFewDistinctOperators>(result)
        assertEquals(0, result.found)
        assertEquals(2, result.required)
    }

    @Test
    fun appleBoundary180DaysRequires2() {
        // exactly 180 days → ≤ 180 bracket → requires 2
        val scts = listOf(
            valid("Operator A", 0),
            valid("Operator B", 1),
        )
        val result = AppleCtPolicy().evaluate(180, scts)
        assertIs<VerificationResult.Success.Trusted>(result)
    }

    @Test
    fun appleBoundary181DaysRequires3() {
        val scts = listOf(
            valid("Operator A", 0),
            valid("Operator B", 1),
        )
        val result = AppleCtPolicy().evaluate(181, scts)
        assertIs<VerificationResult.Failure.TooFewSctsTrusted>(result)
        assertEquals(3, result.required)
    }

    @Test
    fun appleMixOfValidAndInvalidCounts() {
        val scts = listOf(
            valid("Operator A", 0),
            invalid(1),
            valid("Operator B", 2),
        )
        val result = AppleCtPolicy().evaluate(90, scts)
        assertIs<VerificationResult.Success.Trusted>(result)
        assertEquals(2, result.validScts.size)
    }

    @Test
    fun appleOneNullOneNamedOperatorSucceeds() {
        // null operators are excluded from distinct count, but one named operator still only counts as 1
        val scts = listOf(
            valid("Operator A", 0),
            valid(null, 1),
        )
        val result = AppleCtPolicy().evaluate(90, scts)
        assertIs<VerificationResult.Failure.TooFewDistinctOperators>(result)
    }
}
