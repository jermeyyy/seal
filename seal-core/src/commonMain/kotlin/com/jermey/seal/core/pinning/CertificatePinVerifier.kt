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

    /** Whether [host] needs a check at all, so that callers can skip working out its chain. */
    internal fun isPinned(host: String): Boolean = configuration.hostMatcher.matches(normalizeHost(host))

    private suspend fun check(host: String, chain: List<ByteArray>): PinningResult {
        if (!configuration.hostMatcher.matches(host)) return PinningResult.Success.NotPinned
        val chainPins = runCatching {
            chain.map { pinOf(crypto.sha256(CertificateParser.extractSubjectPublicKeyInfo(it))) }
        }

        val first = compare(host, chainPins)
        if (first is PinningResult.Success || first is PinningResult.Failure.NoPins) return first
        // The pins may have changed since the last download.
        repository.refresh()
        return compare(host, chainPins)
    }

    private suspend fun compare(host: String, chainPins: Result<List<String>>): PinningResult {
        val active = repository.current()
            ?: return if (configuration.allowWithoutPins) PinningResult.Success.NoPinsYet else PinningResult.Failure.NoPins
        val hostPins = active.pinSet.pinsFor(host) ?: return PinningResult.Failure.HostNotInPins
        if (!hostPins.enforce) return PinningResult.Success.SwitchedOff
        // Checked only now, so that a chain that Seal can't read doesn't defeat the switches above.
        val pins = chainPins.getOrElse { return PinningResult.Failure.UnreadableChain(it) }
        return when {
            pins.isEmpty() -> PinningResult.Failure.UnreadableChain(cause = null)
            pins.any { it in hostPins.current || it in hostPins.next } ->
                PinningResult.Success.Matched(active.pinSet.sequence, active.isOld)
            else -> PinningResult.Failure.Mismatch(pins)
        }
    }
}
