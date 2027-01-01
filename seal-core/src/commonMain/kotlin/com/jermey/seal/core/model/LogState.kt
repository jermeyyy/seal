package com.jermey.seal.core.model

/**
 * Lifecycle state of a Certificate Transparency log server as published in the
 * Google CT Log List V3.
 *
 * Verification accepts SCTs from logs in every state except [REJECTED]. The other states make no difference yet.
 *
 * @see LogServer
 */
public enum class LogState {
    /** Log has been submitted but is not yet approved for inclusion. */
    PENDING,

    /** Log has passed qualification testing but is not yet usable. */
    QUALIFIED,

    /** Log is active and accepting submissions. */
    USABLE,

    /** Log is no longer accepting new submissions. */
    READ_ONLY,

    /** Log has been permanently decommissioned. */
    RETIRED,

    /** Log has been rejected. SCTs from it are never accepted. */
    REJECTED,
}
