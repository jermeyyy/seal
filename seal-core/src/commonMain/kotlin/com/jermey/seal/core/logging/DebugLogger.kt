package com.jermey.seal.core.logging

/**
 * Sends a diagnostic message to this logger. The message is only built when a logger is set, and a logger that throws
 * can't change the outcome of the verification.
 */
internal inline fun ((message: String) -> Unit)?.log(message: () -> String) {
    if (this == null) return
    try {
        this(message())
    } catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
        // Diagnostics must not affect verification.
    }
}
