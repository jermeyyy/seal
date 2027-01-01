package com.jermey.seal.core.policy

import com.jermey.seal.core.model.SctVerificationResult
import com.jermey.seal.core.model.VerificationResult

/**
 * Apple CT policy implementation.
 *
 * This policy follows the SCT count and operator rules of Apple's Certificate Transparency policy:
 * - Certificate lifetime ≤ 180 days → requires ≥ 2 valid SCTs
 * - Certificate lifetime > 180 days → requires ≥ 3 valid SCTs
 * - **Operator diversity:** at least 2 SCTs must be from distinct log operators (any operators).
 *
 * Unlike [ChromeCtPolicy], this policy counts all valid SCTs together, whether they are embedded in the certificate or
 * sent in the TLS handshake, and applies the lifetime rule to all of them.
 *
 * @see ChromeCtPolicy
 */
public class AppleCtPolicy : CTPolicy {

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

        val requiredScts = if (certificateLifetimeDays <= 180) 2 else 3

        if (validScts.size < requiredScts) {
            return VerificationResult.Failure.TooFewSctsTrusted(
                found = validScts.size,
                required = requiredScts,
            )
        }

        val distinctOperators = validScts
            .mapNotNull { it.logOperator }
            .distinct()
            .size

        if (distinctOperators < 2) {
            return VerificationResult.Failure.TooFewDistinctOperators(
                found = distinctOperators,
                required = 2,
            )
        }

        return VerificationResult.Success.Trusted(validScts)
    }
}
