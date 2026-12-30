package com.jermey.seal.core.pinning

import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

class CertificatePinVerifierTest {
    private val clock = MutableClock()
    private val logged = mutableListOf<Pair<String, PinningResult>>()
    private var downloads = 0
    private var download: suspend () -> SignedPins = { signed(pinFilePayload()) }

    private fun TestScope.verifier(configure: PinningConfigurationBuilder.() -> Unit = {}) = CertificatePinVerifier(
        configuration = pinningConfiguration {
            +HOST
            signingKey = Base64.encode(SIGNING_KEY)
            downloadPins { downloads++; download() }
            logger = { host, result -> logged += host to result }
            configure()
        },
        crypto = FakeCrypto,
        clock = clock,
        scope = backgroundScope,
    )

    private fun chain(vararg keys: String) = keys.map { fakeCertificate(it) }

    @Test
    fun allowsCurrentAndNextKeys() = runTest {
        val verifier = verifier()
        assertEquals(PinningResult.Success.Matched(sequence = 1, pinsAreOld = false), verifier.verify(HOST, chain("server", "ca")))
        assertIs<PinningResult.Success.Matched>(verifier.verify(HOST, chain("upcoming", "ca")))
    }

    @Test
    fun allowsAPinnedCaKey() = runTest {
        assertIs<PinningResult.Success.Matched>(verifier().verify(HOST, chain("anything", "server")))
    }

    @Test
    fun blocksUnknownKeyAndReportsWhatWasSeen() = runTest {
        val verifier = verifier()
        val result = assertIs<PinningResult.Failure.Mismatch>(verifier.verify(HOST, chain("attacker", "ca")))
        assertEquals(listOf(fakePin("attacker"), fakePin("ca")), result.chainPins)
        assertTrue(verifier.shouldBlock(result))
        assertEquals(HOST to (result as PinningResult), logged.single())
    }

    @Test
    fun mismatchRefreshesOnceThenAllowsTheNewKey() = runTest {
        val verifier = verifier()
        verifier.verify(HOST, chain("server"))
        clock.time += 1.minutes
        download = { signed(pinFilePayload(sequence = 2, current = "rotated", next = "later")) }
        assertEquals(2, assertIs<PinningResult.Success.Matched>(verifier.verify(HOST, chain("rotated"))).sequence)
        assertEquals(2, downloads)
    }

    @Test
    fun blocksWithoutPinsUnlessAllowed() = runTest {
        download = { error("offline") }
        val strict = verifier()
        val result = strict.verify(HOST, chain("server"))
        assertEquals(PinningResult.Failure.NoPins, result)
        assertTrue(strict.shouldBlock(result))

        assertEquals(PinningResult.Success.NoPinsYet, verifier { allowWithoutPins = true }.verify(HOST, chain("server")))
    }

    @Test
    fun allowWithoutPinsDoesNotCoverAMissingHost() = runTest {
        download = { signed(pinFilePayload(host = "other.example.com")) }
        val result = verifier { allowWithoutPins = true }.verify(HOST, chain("server"))
        assertEquals(PinningResult.Failure.HostNotInPins, result)
    }

    @Test
    fun missingHostRefreshesOnce() = runTest {
        download = { signed(pinFilePayload(host = "other.example.com")) }
        val verifier = verifier()
        verifier.verify(HOST, chain("server"))
        clock.time += 1.hours
        download = { signed(pinFilePayload(sequence = 2)) }
        assertIs<PinningResult.Success.Matched>(verifier.verify(HOST, chain("server")))
    }

    @Test
    fun enforceFalseSwitchesTheHostOff() = runTest {
        download = { signed(pinFilePayload(enforce = false)) }
        assertEquals(PinningResult.Success.SwitchedOff, verifier().verify(HOST, chain("attacker")))
    }

    @Test
    fun ignoresHostsTheAppDoesNotPin() = runTest {
        assertEquals(PinningResult.Success.NotPinned, verifier().verify("example.org", chain("attacker")))
        assertEquals(0, downloads)
    }

    @Test
    fun trailingDotAndCaseDoNotSkipPinning() = runTest {
        assertIs<PinningResult.Failure.Mismatch>(verifier().verify("API.example.com.", chain("attacker")))
    }

    @Test
    fun emptyOrUnreadableChainFails() = runTest {
        val verifier = verifier()
        assertIs<PinningResult.Failure.UnreadableChain>(verifier.verify(HOST, emptyList()))
        assertIs<PinningResult.Failure.UnreadableChain>(verifier.verify(HOST, listOf(byteArrayOf(1, 2, 3))))
    }

    @Test
    fun unreadableChainDoesNotDefeatTheSwitches() = runTest {
        download = { signed(pinFilePayload(enforce = false)) }
        assertEquals(PinningResult.Success.SwitchedOff, verifier().verify(HOST, listOf(byteArrayOf(1, 2, 3))))

        download = { error("offline") }
        assertEquals(PinningResult.Success.NoPinsYet, verifier { allowWithoutPins = true }.verify(HOST, emptyList()))
    }

    @Test
    fun unreadableChainLooksForASwitchedOffHostOnce() = runTest {
        val verifier = verifier()
        verifier.verify(HOST, chain("server"))
        clock.time += 1.minutes
        download = { signed(pinFilePayload(sequence = 2, enforce = false)) }
        assertEquals(PinningResult.Success.SwitchedOff, verifier.verify(HOST, listOf(byteArrayOf(1, 2, 3))))
    }

    @Test
    fun reportOnlyReportsButNeverBlocks() = runTest {
        val verifier = verifier { reportOnly = true }
        val result = verifier.verify(HOST, chain("attacker"))
        assertIs<PinningResult.Failure.Mismatch>(result)
        assertFalse(verifier.shouldBlock(result))
    }

    @Test
    fun throwingLoggerDoesNotChangeTheResult() = runTest {
        val verifier = verifier { logger = { _, _ -> error("logger bug") } }
        assertIs<PinningResult.Failure.Mismatch>(verifier.verify(HOST, chain("attacker")))
    }
}
