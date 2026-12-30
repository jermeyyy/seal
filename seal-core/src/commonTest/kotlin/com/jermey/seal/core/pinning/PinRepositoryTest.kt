package com.jermey.seal.core.pinning

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class PinRepositoryTest {
    private val clock = MutableClock()
    private val store = FakePinStore()
    private val refreshes = mutableListOf<PinRefreshResult>()
    private var downloads = 0
    private var download: suspend () -> SignedPins = { signed(pinFilePayload()) }

    private fun repository(scope: CoroutineScope, configure: PinningConfigurationBuilder.() -> Unit = {}): PinRepository =
        PinRepository(
            configuration = pinningConfiguration {
                +HOST
                signingKey = Base64.encode(SIGNING_KEY)
                backupSigningKey = Base64.encode(BACKUP_KEY)
                pinStore = store
                onRefresh = { refreshes += it }
                downloadPins { downloads++; download() }
                configure()
            },
            crypto = FakeCrypto,
            clock = clock,
            scope = scope,
        )

    private fun TestScope.repo(configure: PinningConfigurationBuilder.() -> Unit = {}) = repository(backgroundScope, configure)

    @Test
    fun downloadsWhenNothingIsSavedAndSavesTheResult() = runTest {
        assertEquals(1, repo().current()?.pinSet?.sequence)
        assertEquals(1, downloads)
        assertNotNull(store.bytes)

        assertEquals(1, repo().current()?.pinSet?.sequence)
        assertEquals(1, downloads, "a new instance should use the saved pins")
    }

    @Test
    fun acceptsBackupKey() = runTest {
        download = { signed(pinFilePayload(), BACKUP_KEY) }
        assertNotNull(repo().current())
    }

    @Test
    fun neverParsesUnverifiedBytes() = runTest {
        download = { signed(pinFilePayload(), fakeKey("attacker")) }
        var parsed = false
        assertNull(repo { parsePins { parsed = true; PinFile.parsePayload(it) } }.current())
        assertFalse(parsed)
        assertEquals(PinRefreshResult.Rejected(PinRejection.BAD_SIGNATURE), refreshes.single())
        assertNull(store.bytes)
    }

    @Test
    fun parseLambdaReadsCustomFormat() = runTest {
        download = { signed("5|server|upcoming".encodeToByteArray()) }
        val repo = repo {
            parsePins { payload ->
                val (revision, active, upcoming) = payload.decodeToString().split("|")
                PinSet(revision.toLong(), listOf(HostPins(HOST, listOf(fakePin(active)), listOf(fakePin(upcoming)))))
            }
        }
        assertEquals(5, repo.current()?.pinSet?.sequence)
    }

    @Test
    fun rejectsOlderSequenceEvenAfterRestart() = runTest {
        download = { signed(pinFilePayload(sequence = 5)) }
        repo().current()
        clock.time += 2.hours
        download = { signed(pinFilePayload(sequence = 4, current = "leaked")) }
        val restarted = repo()
        restarted.current()
        restarted.refresh()
        assertEquals(PinRefreshResult.Rejected(PinRejection.OLDER_THAN_SAVED), refreshes.last())
        assertEquals(5, restarted.current()?.pinSet?.sequence)
    }

    @Test
    fun rejectsChangedPinsUnderTheSameSequence() = runTest {
        val repo = repo()
        repo.current()
        clock.time += 2.hours
        download = { signed(pinFilePayload(current = "other")) }
        repo.refresh()
        assertEquals(PinRefreshResult.Rejected(PinRejection.SEQUENCE_REUSED), refreshes.last())
    }

    @Test
    fun acceptsANewRefreshTimeUnderTheSameSequence() = runTest {
        val repo = repo()
        repo.current()
        clock.time += 2.hours
        download = { signed(pinFilePayload(refreshAfter = "2027-02-01T00:00:00Z")) }
        repo.refresh()
        assertIs<PinRefreshResult.Updated>(refreshes.last())
        assertNotNull(repo.current()?.pinSet?.refreshAfter)
    }

    @Test
    fun ignoresTamperedSavedPins() = runTest {
        repo().current()
        store.bytes = store.bytes!!.also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        download = { error("offline") }
        assertNull(repo().current())
    }

    @Test
    fun usesTheNewerOfSavedAndBundledPins() = runTest {
        download = { signed(pinFilePayload(sequence = 3)) }
        repo().current()
        assertEquals(9, repo { bundledPins = signed(pinFilePayload(sequence = 9)) }.current()?.pinSet?.sequence)
        assertEquals(3, repo { bundledPins = signed(pinFilePayload(sequence = 2)) }.current()?.pinSet?.sequence)
    }

    @Test
    fun ignoresBundledPinsWithBadSignature() = runTest {
        download = { error("offline") }
        assertNull(repo { bundledPins = signed(pinFilePayload(), fakeKey("attacker")) }.current())
    }

    @Test
    fun failedDownloadKeepsPins() = runTest {
        val repo = repo()
        repo.current()
        clock.time += 2.hours
        download = { error("offline") }
        repo.refresh()
        assertIs<PinRefreshResult.Failed>(refreshes.last())
        assertEquals(1, repo.current()?.pinSet?.sequence)
    }

    @Test
    fun failingParseLambdaKeepsPins() = runTest {
        var broken = false
        val repo = repo { parsePins { if (broken) error("bad json") else PinFile.parsePayload(it) } }
        repo.current()
        clock.time += 2.hours
        broken = true
        download = { signed(pinFilePayload(sequence = 2)) }
        repo.refresh()
        assertIs<PinRefreshResult.Failed>(refreshes.last())
        assertEquals(1, repo.current()?.pinSet?.sequence)
    }

    @Test
    fun hangingDownloadTimesOut() = runTest {
        download = { awaitCancellation() }
        assertNull(repo { downloadTimeout = 3.seconds }.current())
        assertIs<PinRefreshResult.Failed>(refreshes.single())
    }

    @Test
    fun concurrentCallersShareOneDownload() = runTest {
        val gate = CompletableDeferred<Unit>()
        download = { gate.await(); signed(pinFilePayload()) }
        val repo = repo()
        val callers = List(5) { async { repo.current() } }
        runCurrent()
        gate.complete(Unit)
        assertTrue(callers.awaitAll().all { it != null })
        assertEquals(1, downloads)
    }

    @Test
    fun retriesSoonWhenThereAreNoPins() = runTest {
        download = { error("offline") }
        val repo = repo()
        repo.current()
        repo.current()
        assertEquals(1, downloads, "no immediate retry")
        clock.time += 6.seconds
        download = { signed(pinFilePayload()) }
        assertNotNull(repo.current())
    }

    @Test
    fun limitsForcedRefreshes() = runTest {
        val repo = repo()
        repo.current()
        clock.time += 1.minutes
        repo.refresh()
        repo.refresh()
        assertEquals(2, downloads)
        clock.time += 31.seconds
        repo.refresh()
        assertEquals(3, downloads)
    }

    @Test
    fun refreshesInTheBackgroundOnceDue() = runTest {
        download = { signed(pinFilePayload(refreshAfter = "2027-01-01T05:00:00Z")) }
        val repo = repo()
        repo.current()
        clock.time += 4.hours
        repo.current()
        runCurrent()
        assertEquals(1, downloads)

        clock.time += 2.hours
        download = { signed(pinFilePayload(sequence = 2, refreshAfter = "2027-01-02T00:00:00Z")) }
        assertEquals(1, repo.current()?.pinSet?.sequence, "does not wait for the refresh")
        runCurrent()
        assertEquals(2, repo.current()?.pinSet?.sequence)
    }

    @Test
    fun checksDailyWhenNoRefreshTimeIsGiven() = runTest {
        val repo = repo()
        repo.current()
        clock.time += 25.hours
        repo.current()
        runCurrent()
        assertEquals(2, downloads)
    }

    @Test
    fun reportsOldPinsOnlyWhileTheRefreshIsFailing() = runTest {
        download = { signed(pinFilePayload(refreshAfter = "2027-01-01T05:00:00Z")) }
        val repo = repo()
        assertEquals(false, repo.current()?.isOld)
        clock.time += 6.hours
        download = { error("offline") }
        repo.current()
        runCurrent()
        assertEquals(true, repo.current()?.isOld)

        clock.time += 1.hours
        download = { signed(pinFilePayload(refreshAfter = "2027-01-01T05:00:00Z")) }
        repo.current()
        runCurrent()
        assertEquals(false, repo.current()?.isOld, "the server confirmed that these pins are the latest")
        repo.current()
        runCurrent()
        assertEquals(3, downloads, "an unchanged file must not be downloaded on every connection")
    }

    @Test
    fun hangingStoreDoesNotTurnAnUpdateIntoAFailure() = runTest {
        val hanging = object : PinStore {
            override suspend fun read(): ByteArray? = null
            override suspend fun write(bytes: ByteArray) = awaitCancellation()
        }
        assertEquals(1, repo { pinStore = hanging }.current()?.pinSet?.sequence)
        assertEquals(PinRefreshResult.Updated(1), refreshes.single())
    }

    @Test
    fun refreshesWhenTheClockWasSetBack() = runTest {
        val repo = repo()
        repo.current()
        clock.time -= 1000.hours
        repo.current()
        runCurrent()
        assertEquals(2, downloads)
    }
}
