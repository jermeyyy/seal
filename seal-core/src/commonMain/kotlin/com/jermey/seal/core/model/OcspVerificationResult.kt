package com.jermey.seal.core.model

/**
 * Result of standalone OCSP verification.
 */
public sealed class OcspVerificationResult {
    /** OCSP response is valid and certificate is not revoked. */
    public data class Valid(
        public val certStatus: CertStatus,
        public val scts: List<SignedCertificateTimestamp>,
        public val thisUpdate: Long,
        public val nextUpdate: Long?,
    ) : OcspVerificationResult()

    /** Certificate is revoked according to the OCSP response. */
    public data class Revoked(
        public val revocationTime: Long,
        public val reason: RevocationReason?,
    ) : OcspVerificationResult()

    /** OCSP verification failed (network, parsing, no AIA, etc.). */
    public data class Error(
        public val message: String,
        public val cause: Throwable? = null,
    ) : OcspVerificationResult()
}
