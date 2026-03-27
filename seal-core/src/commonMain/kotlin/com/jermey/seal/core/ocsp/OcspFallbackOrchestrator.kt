package com.jermey.seal.core.ocsp

import com.jermey.seal.core.config.OcspFallbackConfiguration
import com.jermey.seal.core.model.OcspVerificationResult
import com.jermey.seal.core.model.SignedCertificateTimestamp

/**
 * Thin wrapper over [OcspVerifier] for CT fallback integration.
 * Attempts OCSP verification to recover additional SCTs when CT verification
 * would otherwise fail.
 */
internal class OcspFallbackOrchestrator(
    private val config: OcspFallbackConfiguration,
    private val verifier: OcspVerifier,
) {
    sealed class FallbackResult {
        data class SctsFound(val scts: List<SignedCertificateTimestamp>) : FallbackResult()
        data object NoSctsInResponse : FallbackResult()
        data object CertificateRevoked : FallbackResult()
        data class Failed(val reason: String) : FallbackResult()
        data object Disabled : FallbackResult()
    }

    suspend fun attemptFallback(
        leafCertDer: ByteArray,
        issuerCertDer: ByteArray?,
    ): FallbackResult {
        if (!config.enabled) return FallbackResult.Disabled
        if (issuerCertDer == null) return FallbackResult.Failed("No issuer certificate available")

        return when (val result = verifier.verify(leafCertDer, issuerCertDer)) {
            is OcspVerificationResult.Revoked -> FallbackResult.CertificateRevoked
            is OcspVerificationResult.Error -> FallbackResult.Failed(result.message)
            is OcspVerificationResult.Valid -> {
                if (result.scts.isNotEmpty()) {
                    FallbackResult.SctsFound(result.scts)
                } else {
                    FallbackResult.NoSctsInResponse
                }
            }
        }
    }
}
