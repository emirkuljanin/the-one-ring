package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.Measurements
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingLinkGate
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.demo.DemoConnectedRing
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.PairedRingStore
import emirkuljanin.one.ring.core.settings.RingSettings
import emirkuljanin.one.ring.core.settings.SyncRecord
import emirkuljanin.one.ring.core.settings.SyncRunResult
import emirkuljanin.one.ring.core.settings.SyncStatusStore
import emirkuljanin.one.ring.core.settings.SyncTrigger
import emirkuljanin.one.ring.core.testing.FakeConnectedRing
import emirkuljanin.one.ring.core.testing.FakeKeyVault
import emirkuljanin.one.ring.core.testing.FakeLog
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.core.testing.FakeRingTransport
import emirkuljanin.one.ring.core.testing.FakeSyncStatusStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class SyncCoordinatorTest {
    private val now = Instant.fromEpochSeconds(1_800_000_000)
    private val clock = object : Clock {
        override fun now(): Instant = now
    }
    private val serial = "FAKE00001234"
    private val paired = PairedRing(serial, "00:11:22:33:44:55", Instant.fromEpochSeconds(1_799_000_000))

    private val core = FakeRingCore()
    private val ring = FakeConnectedRing()
    private val transport = FakeRingTransport(ring)
    private val vault = FakeKeyVault()
    private val pairedStore = FakePairedRingStore()
    private val status = FakeSyncStatusStore()
    private var statusStore: SyncStatusStore = status
    private var refreshed = 0
    private var afterSync: suspend () -> Unit = { refreshed++ }
    private val gate = RingLinkGate()
    private val log = FakeLog()

    private fun coordinator(
        scope: CoroutineScope,
        demoMode: StateFlow<Boolean?> = MutableStateFlow(false),
        dbExists: Boolean = true,
        keyVault: KeyVault = vault,
        pairedRingStore: PairedRingStore = pairedStore,
    ) = DefaultSyncCoordinator(
        ringCore = core,
        connector = RingConnector(
            transport,
            gate,
            patience = 1.minutes,
            timeSource = checkNotNull(scope.coroutineContext[TestCoroutineScheduler]).timeSource,
        ),
        keyVault = keyVault,
        pairedRingStore = pairedRingStore,
        statusStore = statusStore,
        dbPath = "/data/ring.db",
        demoMode = demoMode,
        databaseExists = { dbExists },
        clock = clock,
        scope = scope,
        log = log,
        afterSync = { afterSync() },
    )

    private suspend fun pairWithKey() {
        pairedStore.save(paired, keyNeedsBackup = false)
        vault.store(serial, FakeRingCore.SYNTHETIC_KEY)
    }

    @Test
    fun pairedSyncConnectsToTheRememberedRingAndSucceeds() = runTest {
        pairWithKey()
        val sync = coordinator(backgroundScope)

        val outcome = sync.syncNow(SyncTrigger.Manual)

        assertEquals(SyncOutcome.Success(inserted = 10, eventsSynced = 12), outcome)
        assertEquals(listOf<RingTarget>(RingTarget.Remembered(paired.peripheralId)), transport.connectTargets)
        assertSame(ring, core.syncCalls.single().first)
        assertEquals(true, core.lastSyncHadKey)
        assertTrue(ring.closed, "the link is closed after the sync")
        assertEquals(1, refreshed, "the summary refreshes after a successful sync")
        val state = sync.state.value
        assertFalse(state.isSyncing)
        assertNull(state.stage)
        assertEquals(outcome, state.lastOutcome)
        assertEquals(now, state.lastSyncAt)
        assertEquals(
            SyncTrigger.Manual to SyncRunResult(SyncRunResult.Kind.Synced, events = 12),
            status.records.single().let { it.trigger to it.result },
        )
    }

    @Test
    fun aSyncRemembersWhatTheRingMeasuresAndNeverSwitchesItOn() = runTest {
        pairWithKey()
        val off = Measurements(heartRateOn = false, spo2On = false)
        core.syncResult = core.syncResult.copy(measurements = off)
        coordinator(backgroundScope).syncNow(SyncTrigger.Background)
        assertEquals(off, pairedStore.read().measurements)
        assertNull(pairedStore.read().lastSwitch)
        assertTrue(core.switchCalls.isEmpty())

        core.syncResult = core.syncResult.copy(measurements = null)
        coordinator(backgroundScope).syncNow(SyncTrigger.Manual)
        assertEquals(off, pairedStore.read().measurements, "a ring that didn't say changes nothing")
    }

    @Test
    fun aRingThatNeverSaidIsRememberedAsAsked() = runTest {
        pairWithKey()
        assertFalse(pairedStore.read().measurementsAsked)

        coordinator(backgroundScope).syncNow(SyncTrigger.Manual)

        assertNull(pairedStore.read().measurements)
        assertTrue(pairedStore.read().measurementsAsked)
    }

    @Test
    fun aSyncRemembersTheStepDataSettingAndNeverSwitchesItOn() = runTest {
        pairWithKey()
        coordinator(backgroundScope).syncNow(SyncTrigger.Manual)
        assertNull(pairedStore.read().stepDataOn)
        assertTrue(pairedStore.read().stepDataAsked)

        core.syncResult = core.syncResult.copy(stepDataOn = false)
        coordinator(backgroundScope).syncNow(SyncTrigger.Background)
        assertEquals(false, pairedStore.read().stepDataOn)
        assertTrue(core.stepDataCalls.isEmpty())
    }

    /** Another try with the same key can't work, so the background run waits for the user. */
    @Test
    fun aRejectedKeyIsNotRetried() = runTest {
        pairWithKey()
        core.syncError = RingError.KeyRejected

        val outcome = coordinator(backgroundScope).syncNow(SyncTrigger.Background)

        assertEquals(SyncOutcome.Failed(RingError.KeyRejected, retryable = false), outcome)
    }

    @Test
    fun measurementsThatCannotBeSavedDoNotFailTheSync() = runTest {
        pairWithKey()
        core.syncResult = core.syncResult.copy(measurements = Measurements(heartRateOn = true, spo2On = true))
        val full = object : PairedRingStore by pairedStore {
            override suspend fun saveMeasurements(
                serial: String,
                measurements: Measurements?,
                confirmsSwitch: Boolean,
            ): Unit = throw RingError.Internal("disk full")
        }

        val outcome = coordinator(backgroundScope, pairedRingStore = full).syncNow(SyncTrigger.Manual)

        assertIs<SyncOutcome.Success>(outcome)
    }

    @Test
    fun demoManualSyncSkipsTheLinkTheKeyAndThePairedCheck() = runTest {
        val sync = coordinator(backgroundScope, demoMode = MutableStateFlow(true))

        val outcome = sync.syncNow(SyncTrigger.Manual)

        assertIs<SyncOutcome.Success>(outcome)
        assertSame(DemoConnectedRing, core.syncCalls.single().first)
        assertEquals(false, core.lastSyncHadKey)
        assertTrue(transport.connectTargets.isEmpty())
    }

    /** What opening the app goes by: neither a sync that broke off nor a demo sync counts. */
    @Test
    fun onlyAFinishedSyncWithTheRealRingIsRememberedAsOne() = runTest {
        pairWithKey()
        coordinator(backgroundScope, demoMode = MutableStateFlow(true)).syncNow(SyncTrigger.Manual)
        val sync = coordinator(backgroundScope)
        core.syncError = RingError.Interrupted("synthetic")
        sync.syncNow(SyncTrigger.Manual)
        assertNull(status.lastRingSyncAt.value)

        core.syncError = null
        sync.syncNow(SyncTrigger.Background)
        assertEquals(now, status.lastRingSyncAt.value)
    }

    @Test
    fun switchingDemoOffForgetsTheDemoResult() = runTest {
        val demoMode = MutableStateFlow<Boolean?>(true)
        val sync = coordinator(backgroundScope, demoMode = demoMode, dbExists = false)
        runCurrent()
        sync.syncNow(SyncTrigger.Manual)
        assertIs<SyncOutcome.Success>(sync.state.value.lastOutcome)

        demoMode.value = false
        runCurrent()

        assertNull(sync.state.value.lastOutcome, "a demo result says nothing about the ring")
        assertNull(sync.state.value.lastSyncAt)
    }

    @Test
    fun aSyncThatOutlivesItsDataSourceLeavesNoResult() = runTest {
        val demoMode = MutableStateFlow<Boolean?>(true)
        core.syncGate = CompletableDeferred()
        val sync = coordinator(backgroundScope, demoMode = demoMode, dbExists = false)
        val run = async { sync.syncNow(SyncTrigger.Manual) }
        runCurrent()

        demoMode.value = false
        runCurrent()
        core.syncGate?.complete(Unit)
        run.await()

        assertFalse(sync.state.value.isSyncing)
        assertNull(sync.state.value.lastOutcome)
    }

    @Test
    fun unreadableSettingsFailTheSyncWithTheirOwnMessage() = runTest {
        val unreadable = object : PairedRingStore by pairedStore {
            override suspend fun read(): RingSettings = throw RingError.Internal("settings")
        }

        val outcome = coordinator(backgroundScope, pairedRingStore = unreadable).syncNow(SyncTrigger.Manual)

        assertEquals("settings", assertIs<SyncOutcome.Failed>(outcome).error.message)
        assertTrue(transport.connectTargets.isEmpty())
    }

    @Test
    fun aSyncWaitsUntilTheSettingsSayWhichDataSourceItIs() = runTest {
        val demoMode = MutableStateFlow<Boolean?>(null)
        val sync = coordinator(backgroundScope, demoMode = demoMode)
        val run = async { sync.syncNow(SyncTrigger.Background) }
        runCurrent()
        assertTrue(run.isActive)

        demoMode.value = true

        assertEquals(SyncOutcome.Skipped(SyncOutcome.SkipReason.Demo), run.await())
    }

    @Test
    fun withDemoDataASyncNobodyAskedForIsSkipped() = runTest {
        val sync = coordinator(backgroundScope, demoMode = MutableStateFlow(true))

        for (trigger in listOf(SyncTrigger.Background, SyncTrigger.AppOpened)) {
            assertEquals(SyncOutcome.Skipped(SyncOutcome.SkipReason.Demo), sync.syncNow(trigger))
        }

        assertTrue(core.syncCalls.isEmpty())
        assertEquals(listOf(SyncTrigger.Background, SyncTrigger.AppOpened), status.records.map { it.trigger })
    }

    @Test
    fun withoutAPairedRingTheSyncIsSkipped() = runTest {
        val sync = coordinator(backgroundScope)

        assertEquals(SyncOutcome.Skipped(SyncOutcome.SkipReason.NotPaired), sync.syncNow(SyncTrigger.Manual))
        assertFalse(sync.state.value.isSyncing)
        assertTrue(transport.connectTargets.isEmpty())
    }

    @Test
    fun aPairedRingWithoutAKeyFailsWithoutRetrying() = runTest {
        pairedStore.save(paired, keyNeedsBackup = false)

        val outcome = coordinator(backgroundScope).syncNow(SyncTrigger.Manual)

        assertEquals(SyncOutcome.Failed(RingError.NotPaired, retryable = false), outcome)
        assertTrue(transport.connectTargets.isEmpty(), "no key, no connection")
    }

    @Test
    fun aKeyThatCannotBeReadFailsWithoutRetryingOrConnecting() = runTest {
        pairWithKey()
        val broken = object : KeyVault by vault {
            override suspend fun load(serial: String): String? =
                throw RingError.Failed("couldn't read the stored ring key")
        }

        val outcome =
            assertIs<SyncOutcome.Failed>(coordinator(backgroundScope, keyVault = broken).syncNow(SyncTrigger.Manual))

        assertFalse(outcome.retryable, "a broken key needs an import, not a retry")
        assertTrue(transport.connectTargets.isEmpty())
    }

    @Test
    fun anUnexpectedErrorIsAFailedOutcomeAndTheStateResets() = runTest {
        pairWithKey()
        core.syncError = IllegalStateException("/data/user/0/secret/path exploded")
        val sync = coordinator(backgroundScope)

        val outcome = assertIs<SyncOutcome.Failed>(sync.syncNow(SyncTrigger.Manual))

        assertFalse(outcome.retryable)
        assertFalse("/data/" in outcome.error.message.orEmpty(), "unexpected messages aren't shown")
        assertFalse(sync.state.value.isSyncing, "the spinner always stops")
        assertTrue(ring.closed)
        assertEquals(1, status.records.size)
    }

    @Test
    fun aBrokenSettingsStoreIsAFailedOutcome() = runTest {
        val broken = object : PairedRingStore by pairedStore {
            override suspend fun read(): RingSettings = error("corrupt settings file")
        }

        val sync = coordinator(backgroundScope, pairedRingStore = broken)
        val outcome = assertIs<SyncOutcome.Failed>(sync.syncNow(SyncTrigger.Background))

        assertFalse(outcome.retryable)
        assertIs<RingError.Internal>(outcome.error)
        assertFalse(sync.state.value.isSyncing)
        assertEquals(SyncTrigger.Background, status.records.single().trigger)
    }

    @Test
    fun aCancelledSyncStopsTheSpinnerAndKeepsThePreviousResult() = runTest {
        pairWithKey()
        val appScope = CoroutineScope(backgroundScope.coroutineContext + Job())
        val sync = coordinator(appScope)
        sync.syncNow(SyncTrigger.Manual)
        val previous = sync.state.value.lastOutcome
        core.syncGate = CompletableDeferred()

        appScope.launch { sync.syncNow(SyncTrigger.Manual) }
        runCurrent()
        assertTrue(sync.state.value.isSyncing)
        appScope.cancel()
        runCurrent()

        assertFalse(sync.state.value.isSyncing, "the spinner stops when the app scope is cancelled")
        assertNull(sync.state.value.stage)
        assertEquals(previous, sync.state.value.lastOutcome)
    }

    @Test
    fun aPanicInTheCoreIsNeverRetried() = runTest {
        pairWithKey()
        core.syncError = RingError.Internal()

        val outcome = assertIs<SyncOutcome.Failed>(coordinator(backgroundScope).syncNow(SyncTrigger.Background))

        assertFalse(outcome.retryable)
        assertIs<RingError.Internal>(outcome.error)
    }

    @Test
    fun aKeyStoreThatDidNotRespondIsRetriedButNotConnected() = runTest {
        pairWithKey()
        val glitchy = object : KeyVault by vault {
            override suspend fun load(serial: String): String? =
                throw RingError.Interrupted("the phone's key store didn't respond")
        }

        val outcome =
            assertIs<SyncOutcome.Failed>(
                coordinator(backgroundScope, keyVault = glitchy).syncNow(SyncTrigger.Background),
            )

        assertTrue(outcome.retryable, "a glitch is worth retrying, unlike a broken key")
        assertTrue(transport.connectTargets.isEmpty())
    }

    @Test
    fun aSyncYieldsWhenAnotherTaskHoldsTheLink() = runTest {
        pairWithKey()
        val release = CompletableDeferred<Unit>()
        val test = async { gate.tryWithLink { release.await() } }
        runCurrent()
        val sync = coordinator(backgroundScope)

        val outcome = sync.syncNow(SyncTrigger.Manual)

        assertEquals(SyncOutcome.Skipped(SyncOutcome.SkipReason.Busy), outcome)
        assertTrue(transport.connectTargets.isEmpty(), "never a second link to the ring")
        assertFalse(sync.state.value.isSyncing)
        assertNull(sync.state.value.lastOutcome, "a busy link keeps the previous result on screen")
        assertNull(sync.state.value.stage, "and never flashes the spinner")
        release.complete(Unit)
        test.await()
    }

    @Test
    fun missingPermissionIsItsOwnOutcome() = runTest {
        pairWithKey()
        transport.connectError = TransportError.PermissionMissing()

        assertEquals(SyncOutcome.PermissionMissing, coordinator(backgroundScope).syncNow(SyncTrigger.Background))
    }

    @Test
    fun linkErrorsAreRetryableButSetupErrorsAreNot() = runTest {
        pairWithKey()
        val sync = coordinator(backgroundScope)

        transport.connectError = TransportError.Timeout("connect")
        val timeout = assertIs<SyncOutcome.Failed>(sync.syncNow(SyncTrigger.Background))
        assertTrue(timeout.retryable)
        assertEquals(RingError.Transport.Kind.Timeout, assertIs<RingError.Transport>(timeout.error).kind)

        transport.connectError = TransportError.BluetoothNotReady() // passes by itself
        assertTrue(assertIs<SyncOutcome.Failed>(sync.syncNow(SyncTrigger.Background)).retryable)

        transport.connectError = TransportError.BluetoothOff()
        assertFalse(assertIs<SyncOutcome.Failed>(sync.syncNow(SyncTrigger.Background)).retryable)
    }

    @Test
    fun storageErrorsKeepTheirRetryFlagAndCloseTheLink() = runTest {
        pairWithKey()
        core.syncError = RingError.Storage("storage commit failed", retryable = true, checkpoint = 42)

        val outcome = assertIs<SyncOutcome.Failed>(coordinator(backgroundScope).syncNow(SyncTrigger.Manual))

        assertTrue(outcome.retryable)
        assertTrue(ring.closed)
        assertEquals(0, refreshed, "no refresh after a failed sync")
        assertEquals(SyncRunResult.Kind.Failed, status.records.single().result.kind)
    }

    @Test
    fun progressTagsBecomeStagesAndDiagnosticsAreLogged() = runTest {
        pairWithKey()
        // The diagnostic comes last: it must not clear or change the stage.
        core.syncStages = listOf("auth", "sync", "clock sent: the ring sent something else")
        core.syncGate = CompletableDeferred()
        val sync = coordinator(backgroundScope)

        val run = async { sync.syncNow(SyncTrigger.Manual) }
        runCurrent()

        assertTrue(sync.state.value.isSyncing)
        assertEquals(SyncStage.Downloading, sync.state.value.stage)
        assertEquals(12, sync.state.value.eventsSynced)
        assertEquals(listOf("sync" to "clock sent: the ring sent something else"), log.messages.toList())
        core.syncGate?.complete(Unit)
        run.await()
        assertFalse(sync.state.value.isSyncing)
    }

    @Test
    fun everyKnownTagHasAStage() {
        assertEquals(SyncStage.Connecting, SyncStage.fromTag("auth"))
        assertEquals(SyncStage.Preparing, SyncStage.fromTag("setup"))
        assertEquals(SyncStage.SettingClock, SyncStage.fromTag("time"))
        assertEquals(SyncStage.Downloading, SyncStage.fromTag("sync"))
        assertEquals(SyncStage.Recovering, SyncStage.fromTag("rebase"))
        assertNull(SyncStage.fromTag("anything else"))
    }

    @Test
    fun aManualPullJoinsTheRunningSyncAndABackgroundRunIsSkipped() = runTest {
        pairWithKey()
        core.syncGate = CompletableDeferred()
        val sync = coordinator(backgroundScope)

        val first = async { sync.syncNow(SyncTrigger.Manual) }
        runCurrent()
        val pull = async { sync.syncNow(SyncTrigger.Manual) }
        val background = sync.syncNow(SyncTrigger.Background)
        core.syncGate?.complete(Unit)

        assertEquals(SyncOutcome.Skipped(SyncOutcome.SkipReason.Busy), background)
        assertTrue(
            status.records.any {
                it.trigger == SyncTrigger.Background &&
                    it.result.kind == SyncRunResult.Kind.SkippedBusy
            },
            "the busy background run is recorded for Diagnostics",
        )
        assertEquals(first.await(), pull.await())
        assertEquals(1, core.syncCalls.size, "only one link at a time")
    }

    @Test
    fun onlyASyncThatSomeoneAskedForMayBringUpThePairingDialog() = runTest {
        pairWithKey()
        val sync = coordinator(backgroundScope)

        sync.syncNow(SyncTrigger.Background)
        sync.syncNow(SyncTrigger.AppOpened)
        sync.syncNow(SyncTrigger.Manual)

        val id = paired.peripheralId
        val bondedOnly = RingTarget.Remembered(id, bondedOnly = true)
        assertEquals(listOf<RingTarget>(bondedOnly, bondedOnly, RingTarget.Remembered(id)), transport.connectTargets)
        val triggers = status.records.map { it.trigger }
        assertEquals(listOf(SyncTrigger.Background, SyncTrigger.AppOpened, SyncTrigger.Manual), triggers)
    }

    @Test
    fun openingTheAppJoinsARunningSync() = runTest {
        pairWithKey()
        core.syncGate = CompletableDeferred()
        val sync = coordinator(backgroundScope)
        val worker = launch { sync.syncNow(SyncTrigger.Background) }
        runCurrent()

        val opened = async { sync.syncNow(SyncTrigger.AppOpened) }
        runCurrent()
        worker.cancelAndJoin()
        core.syncGate?.complete(Unit)

        assertIs<SyncOutcome.Success>(opened.await())
        assertEquals(1, core.syncCalls.size)
    }

    /** An iPhone that was locked during a sync, opened again much later. */
    @Test
    fun openingTheAppReplacesAJoinedSyncThatBreaksOffOnce() = runTest {
        pairWithKey()
        core.syncGate = CompletableDeferred()
        core.syncError = RingError.Interrupted("synthetic")
        val sync = coordinator(backgroundScope)
        val old = async { sync.syncNow(SyncTrigger.Manual) }
        runCurrent()
        val opened = async { sync.syncNow(SyncTrigger.AppOpened) }
        runCurrent()

        core.syncGate?.complete(Unit)

        assertIs<SyncOutcome.Failed>(opened.await())
        assertIs<SyncOutcome.Failed>(old.await())
        assertEquals(2, core.syncCalls.size, "the new one failed too, and that's the end of it")
    }

    /** The old sync no longer shows as running, but it hasn't ended either: it can still be joined. */
    @Test
    fun aSyncThatBreaksOffJustAsTheAppOpensIsReplacedToo() = runTest {
        pairWithKey()
        core.syncError = RingError.Interrupted("synthetic")
        val saving = CompletableDeferred<Unit>()
        statusStore = object : SyncStatusStore by status {
            override suspend fun record(record: SyncRecord) {
                saving.await()
                status.record(record)
            }
        }
        val sync = coordinator(backgroundScope)
        launch { sync.syncNow(SyncTrigger.Manual) }
        runCurrent()
        assertFalse(sync.state.value.isSyncing)
        val opened = async { sync.syncNow(SyncTrigger.AppOpened) }
        runCurrent()

        core.syncError = null
        saving.complete(Unit)

        assertIs<SyncOutcome.Success>(opened.await())
        assertEquals(2, core.syncCalls.size)
    }

    @Test
    fun onlyABrokenOffSyncThatWasJoinedIsReplaced() = runTest {
        pairWithKey()
        core.syncError = RingError.Interrupted("synthetic")
        val sync = coordinator(backgroundScope)
        sync.syncNow(SyncTrigger.AppOpened)
        assertEquals(1, core.syncCalls.size, "its own failed try waits for the next opening")

        core.syncGate = CompletableDeferred()
        core.syncError = RingError.KeyRejected
        val old = async { sync.syncNow(SyncTrigger.Manual) }
        runCurrent()
        val opened = async { sync.syncNow(SyncTrigger.AppOpened) }
        runCurrent()
        core.syncGate?.complete(Unit)

        assertEquals(old.await(), opened.await())
        assertEquals(2, core.syncCalls.size, "a new try can't help here")
    }

    @Test
    fun aStoppedBackgroundWorkerStopsItsSync() = runTest {
        pairWithKey()
        core.syncGate = CompletableDeferred()
        val sync = coordinator(backgroundScope)
        val worker = launch { sync.syncNow(SyncTrigger.Background) }
        runCurrent()
        assertTrue(sync.state.value.isSyncing)

        worker.cancelAndJoin()

        assertTrue(ring.closed, "the link is closed before the worker is gone")
        assertFalse(gate.isBusy)
        assertFalse(sync.state.value.isSyncing)
        assertEquals(SyncTrigger.Background, status.records.single().trigger)
        assertTrue("stopped before it finished" in status.records.single().result.detail)
    }

    @Test
    fun aWorkerStoppedRightAfterItsSyncKeepsTheSuccess() = runTest {
        pairWithKey()
        val refresh = CompletableDeferred<Unit>()
        afterSync = {
            refresh.await()
            refreshed++
        }
        val sync = coordinator(backgroundScope)
        val worker = launch { sync.syncNow(SyncTrigger.Background) }
        runCurrent()
        assertIs<SyncOutcome.Success>(sync.state.value.lastOutcome)

        worker.cancel()
        runCurrent()
        refresh.complete(Unit)
        worker.join()

        assertEquals(1, refreshed, "the new data still reaches Today")
        assertEquals(sync.state.value.lastOutcome?.toRunResult(), status.records.single().result)
    }

    @Test
    fun aPullWhileAStoppedRunSavesItsResultStartsANewSync() = runTest {
        pairWithKey()
        val refresh = CompletableDeferred<Unit>()
        afterSync = {
            refresh.await()
            refreshed++
        }
        val sync = coordinator(backgroundScope)
        val worker = launch { sync.syncNow(SyncTrigger.Background) }
        runCurrent()
        worker.cancel()
        runCurrent()

        val pull = async { sync.syncNow(SyncTrigger.Manual) }
        runCurrent()
        assertEquals(1, core.syncCalls.size, "the pull waits for the first run to finish")
        refresh.complete(Unit)

        assertIs<SyncOutcome.Success>(pull.await())
        assertEquals(2, core.syncCalls.size)
        assertEquals(2, refreshed)
        assertEquals(listOf(SyncTrigger.Background, SyncTrigger.Manual), status.records.map { it.trigger })
    }

    @Test
    fun aBackgroundRunKeepsTryingToReachTheRing() = runTest {
        pairWithKey()
        transport.connectError = TransportError.Timeout(TransportError.CONNECT)
        val run = async { coordinator(backgroundScope).syncNow(SyncTrigger.Background) }
        advanceTimeBy(4.seconds) // two tries, 3 s apart
        transport.connectError = null

        assertEquals(SyncOutcome.Success(inserted = 10, eventsSynced = 12), run.await())
        assertEquals(3, transport.connectTargets.size)
        assertEquals(1, status.records.size, "one run, one record")
    }

    @Test
    fun someoneWhoAskedForASyncHearsSoonThatTheRingIsAway() = runTest {
        pairWithKey()
        transport.connectError = TransportError.Timeout(TransportError.CONNECT)
        val sync = coordinator(backgroundScope)

        listOf(SyncTrigger.Manual, SyncTrigger.AppOpened).forEach {
            transport.connectTargets.clear()
            assertIs<SyncOutcome.Failed>(sync.syncNow(it))
            assertEquals(1, transport.connectTargets.size, "$it")
        }
    }

    @Test
    fun aBackgroundRunStopsTryingAgainOnceTheAppJoinsIt() = runTest {
        pairWithKey()
        transport.connectError = TransportError.Timeout(TransportError.CONNECT)
        val sync = coordinator(backgroundScope)
        val background = async { sync.syncNow(SyncTrigger.Background) }
        advanceTimeBy(500.milliseconds) // between the first try and the second
        val manual = async { sync.syncNow(SyncTrigger.Manual) }

        assertIs<SyncOutcome.Failed>(manual.await())
        assertEquals(manual.await(), background.await())
        assertEquals(2, transport.connectTargets.size)
    }

    @Test
    fun openingTheAppDuringABackgroundRunMakesOneTryOfItsOwn() = runTest {
        pairWithKey()
        transport.connectError = TransportError.Timeout(TransportError.CONNECT)
        val sync = coordinator(backgroundScope)
        val background = async { sync.syncNow(SyncTrigger.Background) }
        advanceTimeBy(500.milliseconds) // between the first try and the second
        val opened = async { sync.syncNow(SyncTrigger.AppOpened) }

        assertIs<SyncOutcome.Failed>(background.await())
        assertIs<SyncOutcome.Failed>(opened.await())
        assertEquals(3, transport.connectTargets.size, "two by the joined run, then one more")
        assertEquals(listOf(SyncTrigger.Background, SyncTrigger.AppOpened), status.records.map { it.trigger })
    }

    @Test
    fun aBackgroundWorkerCanBeStoppedBetweenTwoTries() = runTest {
        pairWithKey()
        transport.connectError = TransportError.Timeout(TransportError.CONNECT)
        val worker = launch { coordinator(backgroundScope).syncNow(SyncTrigger.Background) }
        advanceTimeBy(500.milliseconds)

        worker.cancelAndJoin()
        advanceTimeBy(1.minutes)

        assertEquals(1, transport.connectTargets.size)
        assertFalse(gate.isBusy)
        assertEquals(SyncRunResult.Kind.Failed, status.records.single().result.kind)
    }

    @Test
    fun aBackgroundRunStoppedBeforeItStartsIsRecorded() = runTest {
        pairWithKey()
        val sync = coordinator(backgroundScope)
        // Unconfined: the worker reacts to its cancel at once, before the run gets its first turn.
        val worker = launch(UnconfinedTestDispatcher(testScheduler)) { sync.syncNow(SyncTrigger.Background) }

        worker.cancelAndJoin()

        assertTrue("stopped before it finished" in status.records.single().result.detail)
        assertTrue(transport.connectTargets.isEmpty(), "nothing touched the ring")
        assertFalse(sync.state.value.isSyncing)
    }

    @Test
    fun aBackgroundSyncThatAManualPullJoinedOutlivesItsWorker() = runTest {
        pairWithKey()
        core.syncGate = CompletableDeferred()
        val sync = coordinator(backgroundScope)
        val worker = launch { sync.syncNow(SyncTrigger.Background) }
        runCurrent()
        val pull = async { sync.syncNow(SyncTrigger.Manual) }
        runCurrent()

        worker.cancelAndJoin()
        core.syncGate?.complete(Unit)

        assertIs<SyncOutcome.Success>(pull.await())
        assertEquals(1, core.syncCalls.size)
    }

    @Test
    fun leavingTheScreenDoesNotStopAManualSync() = runTest {
        pairWithKey()
        core.syncGate = CompletableDeferred()
        val sync = coordinator(backgroundScope)
        val screen = launch { sync.syncNow(SyncTrigger.Manual) }
        runCurrent()

        screen.cancelAndJoin()
        assertTrue(sync.state.value.isSyncing)
        core.syncGate?.complete(Unit)
        runCurrent()

        assertIs<SyncOutcome.Success>(sync.state.value.lastOutcome)
    }

    @Test
    fun lastSyncTimeComesFromTheDatabaseOnStart() = runTest {
        core.quickSummary = """{"device":{"serial":"$serial","last_sync_unix":1799990000}}"""

        val sync = startedCoordinator(dbExists = true)

        assertEquals(Instant.fromEpochSeconds(1_799_990_000), sync.state.value.lastSyncAt)
    }

    @Test
    fun withoutADatabaseThereIsNoLastSyncTime() = runTest {
        core.quickSummary = """{"device":{"last_sync_unix":1799990000}}"""

        assertNull(startedCoordinator(dbExists = false).state.value.lastSyncAt)
    }

    @Test
    fun aMalformedQuickSummaryIsIgnored() = runTest {
        core.quickSummary = """{"error":"no such table"}"""

        assertNull(startedCoordinator(dbExists = true).state.value.lastSyncAt)
    }

    private fun TestScope.startedCoordinator(dbExists: Boolean): DefaultSyncCoordinator =
        coordinator(backgroundScope, dbExists = dbExists).also { runCurrent() }
}
