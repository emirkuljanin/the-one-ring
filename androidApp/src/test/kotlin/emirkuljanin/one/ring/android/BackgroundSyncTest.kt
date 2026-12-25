package emirkuljanin.one.ring.android

import androidx.work.ListenableWorker.Result
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.data.DefaultSyncCoordinator
import emirkuljanin.one.ring.core.data.SyncOutcome
import emirkuljanin.one.ring.core.log.NoLog
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.SyncRunResult
import emirkuljanin.one.ring.core.settings.SyncTrigger
import emirkuljanin.one.ring.core.testing.FakeKeyVault
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.core.testing.FakeRingTransport
import emirkuljanin.one.ring.core.testing.FakeSyncCoordinator
import emirkuljanin.one.ring.core.testing.FakeSyncStatusStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** What one background run does, and what it tells WorkManager. Over the real coordinator with fakes. */
@OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)
class BackgroundSyncTest {
    private val serial = "FAKE00001234"
    private val paired = PairedRing(serial, "00:11:22:33:44:55", Instant.fromEpochSeconds(1_799_000_000))
    private val core = FakeRingCore()
    private val transport = FakeRingTransport()
    private val status = FakeSyncStatusStore()

    private fun coordinator(
        scope: CoroutineScope,
        demoMode: StateFlow<Boolean?> = MutableStateFlow(false),
        ring: PairedRing? = paired,
    ) = DefaultSyncCoordinator(
        ringCore = core,
        connector = RingConnector(
            transport,
            patience = RingSyncSchedule.CONNECT_PATIENCE,
            timeSource = checkNotNull(scope.coroutineContext[TestCoroutineScheduler]).timeSource,
        ),
        keyVault = FakeKeyVault(mapOf(serial to FakeRingCore.SYNTHETIC_KEY)),
        pairedRingStore = FakePairedRingStore(ring),
        statusStore = status,
        dbPath = "/data/ring.db",
        demoMode = demoMode,
        databaseExists = { false },
        clock = object : Clock {
            override fun now(): Instant = Instant.fromEpochSeconds(1_800_000_000)
        },
        scope = scope,
        log = NoLog,
    )

    private fun assertSkipped(result: Result, reason: SyncRunResult.Kind) {
        assertEquals(Result.success(), result)
        val saved = status.records.single()
        assertEquals(SyncTrigger.Background to SyncRunResult(reason), saved.trigger to saved.result)
        assertTrue("the ring is left alone", transport.connectTargets.isEmpty())
        assertTrue(core.syncCalls.isEmpty())
    }

    @Test
    fun aPairedRingIsSyncedAsABackgroundRun() = runTest {
        val sync = FakeSyncCoordinator()

        assertEquals(Result.success(), backgroundSync(sync, runAttemptCount = 0))

        assertEquals(listOf(SyncTrigger.Background), sync.triggers)
    }

    @Test
    fun demoModeSkipsTheRunAndRecordsIt() = runTest {
        val sync = coordinator(backgroundScope, demoMode = MutableStateFlow(true))

        assertSkipped(backgroundSync(sync, runAttemptCount = 0), SyncRunResult.Kind.SkippedDemo)
    }

    @Test
    fun withoutAPairedRingTheRunIsSkippedAndRecorded() = runTest {
        val sync = coordinator(backgroundScope, ring = null)

        assertSkipped(backgroundSync(sync, runAttemptCount = 0), SyncRunResult.Kind.SkippedNotPaired)
    }

    @Test
    fun aRunWaitsForTheSettingsBeforeItDecides() = runTest {
        val demoMode = MutableStateFlow<Boolean?>(null)
        val run = async { backgroundSync(coordinator(backgroundScope, demoMode), runAttemptCount = 0) }
        runCurrent()
        assertTrue("undecided until the settings are read", run.isActive && status.records.isEmpty())

        demoMode.value = true

        assertSkipped(run.await(), SyncRunResult.Kind.SkippedDemo)
    }

    @Test
    fun aRingThatNeverAnswersIsTriedSeveralTimesAndThenLater() = runTest {
        transport.connectError = TransportError.Timeout(TransportError.CONNECT)
        transport.connectTime = 15.seconds

        val result = backgroundSync(coordinator(backgroundScope), runAttemptCount = 0)

        assertEquals(Result.retry(), result)
        assertEquals("two minutes of trying", 7, transport.connectTargets.size)
        assertEquals(SyncRunResult.Kind.Failed, status.records.single().result.kind)
    }

    @Test
    fun aRunThatTakesTooLongIsStoppedRecordedAndRetried() = runTest {
        core.syncGate = CompletableDeferred() // never completes

        val result = backgroundSync(coordinator(backgroundScope), runAttemptCount = 0)

        assertEquals(Result.retry(), result)
        assertEquals(RUN_TIMEOUT.inWholeMilliseconds, currentTime)
        assertTrue("the link is closed before the worker ends", transport.ring.closed)
        assertEquals(
            SyncRunResult(
                SyncRunResult.Kind.Failed,
                detail = "interrupted: the background sync was stopped before it finished",
            ),
            status.records.single().result,
        )
    }

    @Test
    fun aRetryableFailureIsRetriedThreeTimesThenWaitsForTheNextPeriod() {
        val outOfRange = RingError.Transport(RingError.Transport.Kind.NotFound, "ring not found")
        val failed = SyncOutcome.Failed(outOfRange, retryable = true)

        val results = (0..3).map { workResult(failed, runAttemptCount = it) }

        assertEquals(List(3) { Result.retry() } + Result.failure(), results)
        assertEquals("a run that took too long too", Result.failure(), workResult(null, runAttemptCount = 3))
    }

    @Test
    fun nothingElseIsRetried() {
        val noKey = SyncOutcome.Failed(RingError.NotPaired, retryable = false)

        assertEquals(Result.failure(), workResult(noKey, runAttemptCount = 0))
        assertEquals(Result.failure(), workResult(SyncOutcome.PermissionMissing, runAttemptCount = 0))
        for (reason in SyncOutcome.SkipReason.entries) {
            assertEquals(Result.success(), workResult(SyncOutcome.Skipped(reason), runAttemptCount = 0))
        }
        assertEquals(Result.success(), workResult(SyncOutcome.Success(1, 1), runAttemptCount = 2))
    }
}
