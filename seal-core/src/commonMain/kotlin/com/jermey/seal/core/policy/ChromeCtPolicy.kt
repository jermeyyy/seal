package com.jermey.seal.core.policy

import com.jermey.seal.core.model.Origin
import com.jermey.seal.core.model.SctVerificationResult
import com.jermey.seal.core.model.VerificationResult

/**
 * Chrome CT policy implementation.
 *
 * This policy follows the SCT count and operator rules of
 * [Chrome's CT policy](https://github.com/GoogleChrome/CertificateTransparency/blob/master/ct_policy.md).
 * A certificate has to meet one of these on its own, because SCTs from the two routes are not added together:
 *
 * - **SCTs embedded in the certificate:** valid SCTs from at least 2 distinct logs if the certificate's lifetime is
 *   180 days or less, or from at least 3 if it is longer.
 * - **SCTs sent in the TLS handshake** (TLS extension or stapled OCSP response): at least 2 valid SCTs, whatever the
 *   lifetime.
 *
 * In both cases, at least 2 of those SCTs must come from different log operators. Any operators count, so a Google log
 * is not required. SCTs whose operator is unknown don't count as a distinct operator.
 *
 * @see AppleCtPolicy
 */
public class ChromeCtPolicy : CTPolicy {

    override fun evaluate(
        certificateLifetimeDays: Long,
        sctResults: List<SctVerificationResult>,
    ): VerificationResult {
        val validScts = sctResults.filterIsInstance<SctVerificationResult.Valid>()

        if (validScts.isEmpty()) {
            // Distinguish: no SCTs at all vs all SCTs failed
            return if (sctResults.isEmpty()) {
                VerificationResult.Failure.NoScts
            } else {
                VerificationResult.Failure.LogServersFailed(sctResults)
            }
        }

        val (embedded, handshake) = validScts.partition { it.sct.origin == Origin.EMBEDDED }
        val embeddedFailure = findFailure(embedded, requiredLogs = if (certificateLifetimeDays <= 180) 2 else 3)
        val handshakeFailure = findFailure(handshake, requiredLogs = 2)

        return when {
            embeddedFailure == null || handshakeFailure == null -> VerificationResult.Success.Trusted(validScts)
            embedded.isNotEmpty() -> embeddedFailure
            else -> handshakeFailure
        }
    }

    private fun findFailure(
        scts: List<SctVerificationResult.Valid>,
        requiredLogs: Int,
    ): VerificationResult.Failure? {
        val logs = scts.distinctBy { it.sct.logId }.size
        val operators = scts.mapNotNull { it.logOperator }.distinct().size

        return when {
            logs < requiredLogs ->
                VerificationResult.Failure.TooFewSctsTrusted(found = logs, required = requiredLogs)
            operators < REQUIRED_OPERATORS ->
                VerificationResult.Failure.TooFewDistinctOperators(found = operators, required = REQUIRED_OPERATORS)
            else -> null
        }
    }

    private companion object {
        const val REQUIRED_OPERATORS = 2
    }
}
