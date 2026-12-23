package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.core.testing.FakeSyncCoordinator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)
class OpenSyncTest {
    private var now = Instant.fromEpochSeconds(1_800_000_000)
    private val clock = object : Clock {
        override fun now(): Instant = now
    }
    private val ring = PairedRing("FAKE00001234", "00:11:22:33:44:55", Instant.fromEpochSeconds(1_799_000_000))
    private val store = FakePairedRingStore(ring)
    private val demoMode = MutableStateFlow<Boolean?>(false)
    private val lastRingSyncAt = MutableStateFlow<Instant?>(null)
    private val sync = FakeSyncCoordinator()

    private fun TestScope.openSync() = OpenSync(sync, demoMode, store.settings, lastRingSyncAt, clock, backgroundScope)

    private fun TestScope.open(openSync: OpenSync) {
        openSync.onAppOpened()
        runCurrent()
    }

    @Test
    fun openingTheAppSyncsWhenThereWasNoSyncYet() = runTest {
        open(openSync())

        assertEquals(listOf(SyncTrigger.AppOpened), sync.triggers)
    }

    @Test
    fun aRecentSyncIsGoodForAQuarterOfAnHour() = runTest {
        val openSync = openSync()
        lastRingSyncAt.value = now
        now += 15.minutes - 1.seconds
        open(openSync)
        assertTrue(sync.triggers.isEmpty())

        now += 1.seconds
        open(openSync)
        assertEquals(1, sync.triggers.size)
    }

    /** The phone's clock was put back since: waiting for it to catch up could take months. */
    @Test
    fun aLastSyncAheadOfTheClockDoesNotStopIt() = runTest {
        lastRingSyncAt.value = now + 1.minutes

        open(openSync())

        assertEquals(1, sync.triggers.size)
    }

    /** Turning the phone restarts the screen. The ring is still out of reach a second later. */
    @Test
    fun aFailedTryWaitsAMinute() = runTest {
        sync.outcome = SyncOutcome.Failed(RingError.Interrupted("synthetic"), retryable = true)
        val openSync = openSync()
        open(openSync)
        now += 1.minutes - 1.seconds
        open(openSync)
        assertEquals(1, sync.triggers.size)

        now += 1.seconds
        open(openSync)
        assertEquals(2, sync.triggers.size)
    }

    /** An iPhone that was locked during a sync, opened again much later. */
    @Test
    fun aJoinedSyncThatBreaksOffIsTriedAgainOnce() = runTest {
        sync.mutableState.value = SyncState(isSyncing = true)
        sync.outcome = SyncOutcome.Failed(RingError.Interrupted("synthetic"), retryable = true)

        open(openSync())

        assertEquals(listOf(SyncTrigger.AppOpened, SyncTrigger.AppOpened), sync.triggers)
    }

    @Test
    fun otherwiseTheJoinedSyncIsEnough() = runTest {
        val outcomes = listOf(
            SyncOutcome.Success(inserted = 1, eventsSynced = 1),
            SyncOutcome.Failed(RingError.NotPaired, retryable = false),
        )
        outcomes.forEach {
            sync.mutableState.value = SyncState(isSyncing = true)
            sync.outcome = it
            open(openSync())
        }

        assertEquals(outcomes.size, sync.triggers.size)
    }

    @Test
    fun demoDataAndAMissingRingNeverSyncByThemselves() = runTest {
        demoMode.value = true
        open(openSync())

        demoMode.value = false
        store.settings.value = store.settings.value.copy(ring = null)
        open(openSync())

        assertTrue(sync.triggers.isEmpty())
    }

    @Test
    fun aFreshStartWaitsForTheSettings() = runTest {
        demoMode.value = null
        open(openSync())
        assertTrue(sync.triggers.isEmpty())

        demoMode.value = false
        runCurrent()
        assertEquals(1, sync.triggers.size)
    }

    /** The database's time also moves in a sync that broke off, so Device may say "just now". */
    @Test
    fun aSyncThatBrokeOffDoesNotCount() = runTest {
        sync.mutableState.value = SyncState(lastSyncAt = now - 1.minutes)
        lastRingSyncAt.value = now - 8.hours

        open(openSync())

        assertEquals(1, sync.triggers.size)
    }
}
