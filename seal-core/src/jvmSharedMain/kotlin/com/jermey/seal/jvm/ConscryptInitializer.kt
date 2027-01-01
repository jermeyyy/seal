package com.jermey.seal.jvm

import org.conscrypt.Conscrypt
import java.security.Security
import java.util.logging.Logger
import javax.net.ssl.SSLSocket

/**
 * Registers Conscrypt as the first security provider. Seal needs it to read SCTs from the TLS extension.
 *
 * Call [initialize] once before you build an HTTP client, such as in `Application.onCreate()` on Android or at
 * program start on desktop. Without it, only SCTs embedded in the certificate are checked.
 */
public object ConscryptInitializer {
    private val logger = Logger.getLogger("SealCT")
    private var initialized = false
    private var available = false

    /** Whether [initialize] was called and could load Conscrypt. */
    public val isAvailable: Boolean get() = available

    /** Registers Conscrypt. Logs a warning if it can't be loaded. Further calls do nothing. */
    public fun initialize() {
        if (!initialized) {
            initialized = true
            try {
                Security.insertProviderAt(Conscrypt.newProvider(), 1)
                available = true
            } catch (t: Throwable) {
                logger.warning(
                    "Conscrypt native library unavailable (${t.message}). " +
                        "TLS extension SCTs and OCSP SCTs will not be available."
                )
            }
        }
    }

    /** Whether [socket] was created by Conscrypt. Always `false` if Conscrypt isn't [available][isAvailable]. */
    public fun isConscryptSocket(socket: SSLSocket): Boolean {
        if (!available) return false
        return Conscrypt.isConscrypt(socket)
    }
}
