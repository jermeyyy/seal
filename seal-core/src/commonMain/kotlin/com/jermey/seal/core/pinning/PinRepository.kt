package com.jermey.seal.core.pinning

import com.jermey.seal.core.crypto.CryptoVerifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.io.encoding.Base64
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val DEFAULT_REFRESH_INTERVAL = 1.days
private val MIN_REFRESH_INTERVAL = 1.hours
private val RETRY_INTERVAL = 30.seconds
private val RETRY_INTERVAL_WITHOUT_PINS = 5.seconds
private val STORE_TIMEOUT = 5.seconds

/** @property isOld Whether newer pins are due but the last download failed. */
internal class ActivePins(val pinSet: PinSet, val isOld: Boolean)

/** Loads, downloads, verifies and saves pins. Only pins with a valid signature ever leave this class. */
internal class PinRepository(
    private val configuration: PinningConfiguration,
    crypto: CryptoVerifier,
    private val clock: Clock,
    private val scope: CoroutineScope,
) {
    /** @property confirmedAt When the server last returned these pins, or `null` for bundled pins. */
    private class Pins(val signed: SignedPins, val pinSet: PinSet, val confirmedAt: Instant?)

    private class Attempt(val finishedAt: Instant, val succeeded: Boolean)

    private val signatureVerifier = PinSignatureVerifier(configuration.signingKeys, crypto)
    private val loadLock = Mutex()
    private val downloadLock = Mutex()
    private val loaded = MutableStateFlow(false)
    private val pins = MutableStateFlow<Pins?>(null)
    private val lastAttempt = MutableStateFlow<Attempt?>(null)

    /** Returns the pins to enforce. Waits for a download only if there are none yet. */
    suspend fun current(): ActivePins? {
        load()
        if (pins.value == null) download(RETRY_INTERVAL_WITHOUT_PINS)
        val active = pins.value ?: return null
        val due = isDue(active)
        if (due) scope.launch { download(RETRY_INTERVAL) }
        return ActivePins(active.pinSet, isOld = due && lastAttempt.value?.succeeded == false)
    }

    /** Looks for newer pins now, unless that was tried moments ago. */
    suspend fun refresh() {
        load()
        download(RETRY_INTERVAL)
    }

    private fun isDue(pins: Pins): Boolean {
        val now = clock.now()
        // A confirmation from the future means that the clock was set back, so its time says nothing.
        val confirmedAt = pins.confirmedAt?.also { if (it > now) return true }
        val refreshAt = pins.pinSet.refreshAfter ?: confirmedAt?.plus(DEFAULT_REFRESH_INTERVAL) ?: return true
        return now >= refreshAt && (confirmedAt == null || now >= confirmedAt + MIN_REFRESH_INTERVAL)
    }

    private suspend fun load() {
        if (loaded.value) return
        loadLock.withLock {
            if (loaded.value) return
            pins.value = listOfNotNull(readSaved(), configuration.bundledPins?.let { verifyOrNull(it, confirmedAt = null) })
                .maxByOrNull { it.pinSet.sequence }
            loaded.value = true
        }
    }

    /**
     * Runs at most one download at a time. Callers that waited for a running download share its outcome, because
     * [minimumInterval] counts from when it finished.
     */
    private suspend fun download(minimumInterval: Duration) {
        downloadLock.withLock {
            val last = lastAttempt.value
            // A negative age means that the device clock was set back, which must not stop refreshes.
            if (last != null && clock.now() - last.finishedAt in Duration.ZERO..<minimumInterval) return

            val result = tryDownload()
            val succeeded = result is PinRefreshResult.Updated || result is PinRefreshResult.Unchanged
            lastAttempt.value = Attempt(clock.now(), succeeded)
            runCatchingUserCode { configuration.onRefresh?.invoke(result) }
        }
    }

    private suspend fun tryDownload(): PinRefreshResult = try {
        val downloaded = withTimeoutOrNull(configuration.downloadTimeout) {
            val signed = configuration.download()
            val pinSet = if (signatureVerifier.isValid(signed)) configuration.parse(signed.payload.copyOf()) else null
            signed to pinSet
        }
        val (signed, pinSet) = downloaded ?: (null to null)
        when {
            signed == null -> PinRefreshResult.Failed(
                IllegalStateException("Pin download took longer than ${configuration.downloadTimeout}"),
            )
            pinSet == null -> PinRefreshResult.Rejected(PinRejection.BAD_SIGNATURE)
            else -> accept(Pins(signed, pinSet, clock.now()))
        }
    } catch (e: CancellationException) {
        // The caller was cancelled, or a timeout inside a user's lambda fired. Only the first one is passed on.
        currentCoroutineContext().ensureActive()
        PinRefreshResult.Failed(e)
    } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
        PinRefreshResult.Failed(e)
    }

    private suspend fun accept(new: Pins): PinRefreshResult {
        val old = pins.value
        if (old != null) {
            if (new.pinSet.sequence < old.pinSet.sequence) {
                return PinRefreshResult.Rejected(PinRejection.OLDER_THAN_SAVED)
            }
            if (new.pinSet.sequence == old.pinSet.sequence && new.pinSet.hosts.toSet() != old.pinSet.hosts.toSet()) {
                return PinRefreshResult.Rejected(PinRejection.SEQUENCE_REUSED)
            }
        }
        pins.value = new
        runCatchingUserCode {
            withTimeoutOrNull(STORE_TIMEOUT) { configuration.pinStore.write(encode(new.signed, clock.now())) }
        }
        return if (old != null && new.signed.payload.contentEquals(old.signed.payload)) {
            PinRefreshResult.Unchanged
        } else {
            PinRefreshResult.Updated(new.pinSet.sequence)
        }
    }

    private suspend fun readSaved(): Pins? = runCatchingUserCode {
        val (savedAt, signed) = decode(configuration.pinStore.read() ?: return@runCatchingUserCode null)
        verifyOrNull(signed, confirmedAt = minOf(savedAt, clock.now()))
    }

    private suspend fun verifyOrNull(signed: SignedPins, confirmedAt: Instant?): Pins? = runCatchingUserCode {
        if (signatureVerifier.isValid(signed)) Pins(signed, configuration.parse(signed.payload.copyOf()), confirmedAt) else null
    }
}

/** Runs code supplied by the app, whose failure must not affect the connection. */
internal suspend fun <T> runCatchingUserCode(block: suspend () -> T): T? = try {
    block()
} catch (_: CancellationException) {
    currentCoroutineContext().ensureActive()
    null
} catch (@Suppress("TooGenericExceptionCaught") _: Exception) {
    null
}

private fun encode(signed: SignedPins, savedAt: Instant): ByteArray =
    "$savedAt\n${Base64.encode(signed.payload)}\n${Base64.encode(signed.signature)}".encodeToByteArray()

private fun decode(bytes: ByteArray): Pair<Instant, SignedPins> {
    val (savedAt, payload, signature) = bytes.decodeToString().split("\n")
    return Instant.parse(savedAt) to SignedPins(Base64.decode(payload), Base64.decode(signature))
}
