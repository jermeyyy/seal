package com.jermey.seal.core.pinning

import com.jermey.seal.core.crypto.CryptoVerifier
import com.jermey.seal.core.crypto.createCryptoVerifier
import com.jermey.seal.core.x509.CertificateParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.time.Clock

/**
 * Checks certificate chains against dynamically downloaded pins.
 *
 * Keep one instance for as long as the client that uses it, because it holds the downloaded pins.
 */
public class CertificatePinVerifier internal constructor(
    private val configuration: PinningConfiguration,
    private val crypto: CryptoVerifier,
    clock: Clock,
    scope: CoroutineScope,
) {
    private val repository = PinRepository(configuration, crypto, clock, scope)

    public constructor(configuration: PinningConfiguration) : this(
        configuration = configuration,
        crypto = createCryptoVerifier(),
        clock = Clock.System,
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    )

    /**
     * Checks the connection to [host].
     *
     * This adds to the system's certificate checks and doesn't replace them.
     *
     * @param chain DER certificates of the chain **that the system validated**, starting with the server's own.
     * Never pass the unvalidated list that the server sent: anyone can add a pinned CA certificate to that.
     */
    public suspend fun verify(host: String, chain: List<ByteArray>): PinningResult {
        val result = check(normalizeHost(host), chain)
        runCatchingUserCode { configuration.logger?.invoke(host, result) }
        return result
    }

    /** Whether a connection with this [result] must be refused. */
    public fun shouldBlock(result: PinningResult): Boolean =
        result is PinningResult.Failure && !configuration.reportOnly

    private suspend fun check(host: String, chain: List<ByteArray>): PinningResult {
        if (!configuration.hostMatcher.matches(host)) return PinningResult.Success.NotPinned
        val chainPins = try {
            chain.map { pinOf(crypto.sha256(CertificateParser.extractSubjectPublicKeyInfo(it))) }
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            return PinningResult.Failure.UnreadableChain(e)
        }
        if (chainPins.isEmpty()) return PinningResult.Failure.UnreadableChain(cause = null)

        val first = compare(host, chainPins)
        if (first !is PinningResult.Failure.Mismatch && first !is PinningResult.Failure.HostNotInPins) return first
        // The pins may have changed since the last download.
        repository.refresh()
        return compare(host, chainPins)
    }

    private suspend fun compare(host: String, chainPins: List<String>): PinningResult {
        val active = repository.current()
            ?: return if (configuration.allowWithoutPins) PinningResult.Success.NoPinsYet else PinningResult.Failure.NoPins
        val hostPins = active.pinSet.pinsFor(host) ?: return PinningResult.Failure.HostNotInPins
        return when {
            !hostPins.enforce -> PinningResult.Success.SwitchedOff
            chainPins.any { it in hostPins.current || it in hostPins.next } ->
                PinningResult.Success.Matched(active.pinSet.sequence, active.isOld)
            else -> PinningResult.Failure.Mismatch(chainPins)
        }
    }
}
