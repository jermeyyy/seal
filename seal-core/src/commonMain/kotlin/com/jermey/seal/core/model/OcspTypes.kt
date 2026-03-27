package com.jermey.seal.core.model

/**
 * OCSP certificate status per RFC 6960.
 */
public enum class CertStatus { GOOD, REVOKED, UNKNOWN }

/**
 * Revocation reason codes per RFC 5280 §5.3.1.
 */
public enum class RevocationReason {
    UNSPECIFIED,
    KEY_COMPROMISE,
    CA_COMPROMISE,
    AFFILIATION_CHANGED,
    SUPERSEDED,
    CESSATION_OF_OPERATION,
    CERTIFICATE_HOLD,
    REMOVE_FROM_CRL,
    PRIVILEGE_WITHDRAWN,
    AA_COMPROMISE,
}
