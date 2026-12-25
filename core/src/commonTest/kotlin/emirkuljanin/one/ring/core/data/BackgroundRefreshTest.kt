package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.BackgroundRefresh.Companion.AGAIN_AFTER
import emirkuljanin.one.ring.core.data.BackgroundRefresh.Companion.NEXT_AFTER
import emirkuljanin.one.ring.core.settings.BackgroundWakes
import emirkuljanin.one.ring.core.settings.SyncTrigger
import emirkuljanin.one.ring.core.settings.WakeAnswer
import emirkuljanin.one.ring.core.testing.FakeBackgroundWakeStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)
class BackgroundRefreshTest {
    private val now = Instant.fromEpochSeconds(1_800_000_000)
    private val clock = object : Clock {
        override fun now(): Instant = now
    }
    private val lastRingSyncAt = MutableStateFlow<Instant?>(now)

    /** What happened, in order: a sync, planning the reminders, or asking iOS for the next run. */
    private val events = mutableListOf<Any>()

    /** One after the other; the last one stays. */
    private val outcomes = mutableListOf<SyncOutcome>(SyncOutcome.Success(inserted = 1, eventsSynced = 1))
    private var hangs = false

    private val coordinator = object : SyncCoordinator {
        override val state = MutableStateFlow(SyncState())

        override suspend fun syncNow(trigger: SyncTrigger, mayStartAgain: () -> Boolean): SyncOutcome {
            events += trigger
            if (hangs) awaitCancellation()
            return if (outcomes.size > 1) outcomes.removeAt(0) else outcomes.single()
        }
    }

    private val wakes = FakeBackgroundWakeStore()
    private var answer = WakeAnswer.Accepted

    private val refresh = BackgroundRefresh(
        syncCoordinator = coordinator,
        lastRingSyncAt = lastRingSyncAt,
        planReminders = { events += REMINDERS },
        askFor = {
            events += it
            answer
        },
        wakes = wakes,
        clock = clock,
    )

    /** The request comes first, so there is a next run even if iOS ends the app in the middle of this one. */
    @Test
    fun aRunAsksForTheNextOneThenSyncsThenMovesTheReminder() = runTest {
        assertTrue(refresh.run())

        assertEquals(listOf<Any>(NEXT_AFTER, SyncTrigger.Background, REMINDERS), events)
    }

    @Test
    fun aFailureThatMayPassGetsAnotherTrySoon() = runTest {
        outcomes[0] = SyncOutcome.Failed(RingError.Interrupted("synthetic"), retryable = true)

        assertFalse(refresh.run())

        assertEquals(AGAIN_AFTER, events.last())
    }

    /** A rejected key or a missing permission needs the user: trying more often only costs battery. */
    @Test
    fun whatOnlyTheUserCanFixWaitsForTheNextRun() = runTest {
        val outcomesToWaitFor = listOf(
            SyncOutcome.Failed(RingError.NotPaired, retryable = false) to false,
            SyncOutcome.PermissionMissing to false,
            SyncOutcome.Skipped(SyncOutcome.SkipReason.Demo) to true,
            SyncOutcome.Skipped(SyncOutcome.SkipReason.NotPaired) to true,
        )
        outcomesToWaitFor.forEach { (outcome, wentWell) ->
            events.clear()
            outcomes[0] = outcome

            assertEquals(wentWell, refresh.run(), "$outcome")
            assertEquals(listOf<Any>(NEXT_AFTER), events.filterIsInstance<Duration>(), "$outcome")
        }
    }

    @Test
    fun whenIosEndsTheTimeTheSyncStopsAndGetsAnotherTrySoon() = runTest {
        hangs = true
        val run = launch { refresh.run() }
        runCurrent()

        run.cancelAndJoin()

        assertEquals(listOf<Any>(NEXT_AFTER, SyncTrigger.Background, AGAIN_AFTER), events)
    }

    /** A sync that iOS paused with the app, for example when the phone was locked. */
    @Test
    fun aSyncThatIsStillRunningIsWaitedFor() = runTest {
        val busy = SyncOutcome.Skipped(SyncOutcome.SkipReason.Busy)
        outcomes.addAll(0, listOf(busy, busy))

        assertTrue(refresh.run())

        assertEquals(3, events.count { it == SyncTrigger.Background })
        assertEquals(listOf<Any>(NEXT_AFTER), events.filterIsInstance<Duration>())
    }

    /** Every try is stored as the last run, so it doesn't keep trying while the other sync goes on. */
    @Test
    fun itTriesAgainOnlyWhenTheRunningSyncHasEnded() = runTest {
        outcomes.add(0, SyncOutcome.Skipped(SyncOutcome.SkipReason.Busy))
        coordinator.state.value = SyncState(isSyncing = true)
        val run = launch { refresh.run() }
        advanceTimeBy(20.seconds)
        assertEquals(1, events.count { it == SyncTrigger.Background })

        coordinator.state.value = SyncState()
        run.join()

        assertEquals(2, events.count { it == SyncTrigger.Background })
    }

    @Test
    fun whenIosEndsTheTimeDuringTheWaitItGetsAnotherTrySoon() = runTest {
        outcomes[0] = SyncOutcome.Skipped(SyncOutcome.SkipReason.Busy)
        coordinator.state.value = SyncState(isSyncing = true)
        val run = launch { refresh.run() }
        advanceTimeBy(20.seconds)

        run.cancelAndJoin()

        assertEquals(listOf<Any>(NEXT_AFTER, SyncTrigger.Background, AGAIN_AFTER), events)
    }

    @Test
    fun leavingTheAppCountsFromTheLastSyncThatWorked() = runTest {
        val waits = mapOf(
            now to NEXT_AFTER,
            now - 1.hours to 2.hours,
            now - 2.hours - 45.minutes to AGAIN_AFTER,
            now - 2.days to AGAIN_AFTER,
            null to AGAIN_AFTER,
            now + 2.days to NEXT_AFTER, // the phone's clock was put back since
        )
        waits.forEach { (lastSync, wait) ->
            events.clear()
            lastRingSyncAt.value = lastSync

            refresh.onAppLeft()

            assertEquals(listOf<Any>(wait), events, "$lastSync")
        }
    }

    /** Diagnostics tells "iOS never started one" from "it started, and iOS ended it early". */
    @Test
    fun aRunThatIosEndsIsStillKnownToHaveStarted() = runTest {
        hangs = true
        val run = launch { refresh.run() }
        runCurrent()
        run.cancelAndJoin()

        assertEquals(BackgroundWakes(askedAt = now, WakeAnswer.Accepted, wokenAt = now), wakes.wakes.value)
    }

    @Test
    fun aRefusalIsKept() = runTest {
        answer = WakeAnswer.NotPermitted

        refresh.onAppLeft()

        assertEquals(BackgroundWakes(askedAt = now, WakeAnswer.NotPermitted, wokenAt = null), wakes.wakes.value)
    }

    private companion object {
        const val REMINDERS = "reminders"
    }
}
