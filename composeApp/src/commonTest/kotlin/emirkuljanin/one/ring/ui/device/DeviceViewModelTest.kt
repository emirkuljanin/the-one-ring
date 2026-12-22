package emirkuljanin.one.ring.ui.device

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.SyncOutcome
import emirkuljanin.one.ring.core.data.SyncStage
import emirkuljanin.one.ring.core.data.SyncState
import emirkuljanin.one.ring.core.data.SyncTrigger
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.PairedRingStore
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.core.testing.FakeSyncCoordinator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class DeviceViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private var now = Instant.parse("2026-12-18T09:00:00Z")
    private val clock = object : Clock {
        override fun now(): Instant = now
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val pairedStore = FakePairedRingStore()

    private fun viewModel(sync: FakeSyncCoordinator, demo: Boolean = false, ticks: Flow<Unit> = flowOf(Unit)) =
        DeviceViewModel(sync, MutableStateFlow(demo), pairedStore, clock, TimeZone.UTC, ticks)

    /** Like the screen: the state is only live while observed (WhileSubscribed). */
    private fun TestScope.observe(vm: DeviceViewModel) {
        backgroundScope.launch { vm.state.collect {} }
    }

    @Test
    fun syncingShowsTheStageAndProgress() = runTest(dispatcher) {
        val sync = FakeSyncCoordinator()
        val vm = viewModel(sync, demo = true)
        observe(vm)

        sync.mutableState.value = SyncState(isSyncing = true, stage = SyncStage.Downloading, eventsSynced = 120)
        advanceUntilIdle()

        val card = vm.state.value.sync
        assertTrue(card.isSyncing)
        assertEquals("Downloading · 120 events", card.progress)
        assertEquals("Never", card.lastSync)
    }

    @Test
    fun theLinkedRingAndItsMissingBackupShow() = runTest(dispatcher) {
        val vm = viewModel(FakeSyncCoordinator())
        observe(vm)
        advanceUntilIdle()
        assertEquals(RingCard(serialTail = null, needsBackup = false), vm.state.value.ring)

        pairedStore.save(PairedRing("FAKE00001234", "00:11:22:33:44:55", now), keyNeedsBackup = true)
        advanceUntilIdle()
        assertEquals(RingCard(serialTail = "…1234", needsBackup = true), vm.state.value.ring)

        pairedStore.confirmKeyBackup()
        advanceUntilIdle()
        assertFalse(vm.state.value.ring.needsBackup)
    }

    /** The reminder also reads "due" while the settings can't be read. */
    @Test
    fun withoutARingThereIsNothingToBackUp() = runTest(dispatcher) {
        val unreadable = FakePairedRingStore(keyNeedsBackup = true)
        val vm = DeviceViewModel(
            FakeSyncCoordinator(),
            MutableStateFlow(false),
            unreadable,
            clock,
            TimeZone.UTC,
            flowOf(Unit),
        )
        observe(vm)
        advanceUntilIdle()

        assertFalse(vm.state.value.ring.needsBackup)
    }

    @Test
    fun theDemoSwitchIsStored() = runTest(dispatcher) {
        val vm = viewModel(FakeSyncCoordinator())

        vm.setDemo(true)
        advanceUntilIdle()
        assertEquals(true, pairedStore.demoOverride.first())

        vm.setDemo(false)
        advanceUntilIdle()
        assertEquals(false, pairedStore.demoOverride.first())
    }

    @Test
    fun aDemoSwitchThatCannotBeSavedSaysSo() = runTest(dispatcher) {
        val full = object : PairedRingStore by pairedStore {
            override suspend fun setDemoOverride(on: Boolean?) = throw RingError.Internal("disk full")
        }
        val vm = DeviceViewModel(
            FakeSyncCoordinator(),
            MutableStateFlow(false),
            full,
            clock,
            TimeZone.UTC,
            flowOf(Unit),
        )
        observe(vm)

        vm.setDemo(true)
        runCurrent()

        assertEquals("Couldn't save the demo data setting: try again", vm.state.value.sync.notice)
    }

    @Test
    fun syncNowIsAManualSync() = runTest(dispatcher) {
        val sync = FakeSyncCoordinator()
        val vm = viewModel(sync)
        observe(vm)

        vm.syncNow()
        advanceUntilIdle()

        assertEquals(listOf(SyncTrigger.Manual), sync.triggers)
        assertEquals("Synced 12 events", vm.state.value.sync.result)
        assertFalse(vm.state.value.sync.resultIsError)
        assertNull(vm.state.value.sync.notice, "the notice is only for a busy link")
    }

    @Test
    fun aTapWhileTheLinkIsBusySaysSoBriefly() = runTest(dispatcher) {
        val sync = FakeSyncCoordinator(outcome = SyncOutcome.Skipped(SyncOutcome.SkipReason.Busy))
        val vm = viewModel(sync)
        observe(vm)

        vm.syncNow()
        runCurrent()

        assertEquals("The ring is busy with another task: try again in a moment", vm.state.value.sync.notice)
        advanceTimeBy(5.seconds)
        assertNull(vm.state.value.sync.notice, "the notice clears on its own")
    }

    @Test
    fun theBusyNoticeClearsWhenAnotherSyncStarts() = runTest(dispatcher) {
        val sync = FakeSyncCoordinator(outcome = SyncOutcome.Skipped(SyncOutcome.SkipReason.Busy))
        val vm = viewModel(sync)
        observe(vm)
        vm.syncNow()
        runCurrent()

        // A background sync starts and finishes within the notice's 4 s.
        sync.mutableState.value = SyncState(isSyncing = true, stage = SyncStage.Connecting)
        runCurrent()
        sync.mutableState.value = SyncState(lastOutcome = SyncOutcome.Success(inserted = 1, eventsSynced = 2))
        runCurrent()

        assertNull(vm.state.value.sync.notice, "no busy notice next to the newer result")
        assertEquals("Synced 2 events", vm.state.value.sync.result)
    }

    @Test
    fun theAgeLabelMovesOnWithTheClock() = runTest(dispatcher) {
        val sync = FakeSyncCoordinator(initial = SyncState(lastSyncAt = now))
        val ticks = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
        val vm = viewModel(sync, ticks = ticks)
        observe(vm)
        advanceUntilIdle()
        assertEquals("09:00 · just now", vm.state.value.sync.lastSync)

        now += 61.minutes
        ticks.emit(Unit)
        advanceUntilIdle()

        assertEquals("09:00 · 1 h ago", vm.state.value.sync.lastSync)
    }

    @Test
    fun lastSyncShowsLocalTimeAndAge() {
        assertEquals("06:00 · 3 h ago", lastSyncLabel(now - 3.hours, now, TimeZone.UTC))
        assertEquals("08:55 · 5 min ago", lastSyncLabel(now - 5.minutes, now, TimeZone.UTC))
        assertEquals("08:59 · just now", lastSyncLabel(now - 30.seconds, now, TimeZone.UTC))
        assertEquals("09:00 · 3 days ago", lastSyncLabel(now - 3.days, now, TimeZone.UTC))
    }

    @Test
    fun outcomesReadAsPlainWords() {
        assertEquals("No ring paired yet", outcomeMessage(SyncOutcome.Skipped(SyncOutcome.SkipReason.NotPaired)))
        assertEquals(
            "Coming in a later phase: the bluetooth link",
            outcomeMessage(SyncOutcome.Failed(RingError.NotBuiltYet("The Bluetooth link"), retryable = false)),
        )
        assertEquals(
            "Sync failed: timed out: connect (try again)",
            outcomeMessage(
                SyncOutcome.Failed(RingError.Transport(RingError.Transport.Kind.Timeout, "timed out: connect"), true),
            ),
        )
    }

    @Test
    fun failuresAreShownAsErrors() = runTest(dispatcher) {
        val sync = FakeSyncCoordinator(outcome = SyncOutcome.PermissionMissing)
        val vm = viewModel(sync)
        observe(vm)

        vm.syncNow()
        advanceUntilIdle()

        assertTrue(vm.state.value.sync.resultIsError)
        assertEquals("Bluetooth permission is needed to sync", vm.state.value.sync.result)
        assertNull(vm.state.value.sync.notice)
    }
}
