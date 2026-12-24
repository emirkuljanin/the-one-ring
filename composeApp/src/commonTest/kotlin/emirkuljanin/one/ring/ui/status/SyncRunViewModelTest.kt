package emirkuljanin.one.ring.ui.status

import emirkuljanin.one.ring.core.settings.SyncRecord
import emirkuljanin.one.ring.core.settings.SyncRunResult
import emirkuljanin.one.ring.core.settings.SyncRunResult.Kind
import emirkuljanin.one.ring.core.settings.SyncTrigger
import emirkuljanin.one.ring.core.testing.FakeSyncStatusStore
import emirkuljanin.one.ring.ui.text.english
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class SyncRunViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = FakeSyncStatusStore()
    private var now = Instant.parse("2026-12-18T09:00:00Z")
    private val clock = object : Clock {
        override fun now(): Instant = now
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun showsTheNewestRunItsLocalTimeAndItsAge() = runTest(dispatcher) {
        val vm = SyncRunViewModel(store, clock, TimeZone.of("+05:30"))
        assertEquals(SyncRunUiState.Loading, vm.state.value)
        backgroundScope.launch { vm.state.collect {} }
        runCurrent()
        assertEquals(SyncRunUiState.Empty, vm.state.value)

        store.record(SyncRecord(now - 3.hours, SyncTrigger.Background, SyncRunResult(Kind.SkippedDemo)))
        runCurrent()
        assertEquals("Background · 11:30 · 3 h ago" to "Skipped: demo data", vm.texts())

        store.record(SyncRecord(now, SyncTrigger.Manual, SyncRunResult(Kind.Synced, events = 240)))
        now += 1.minutes
        advanceTimeBy(1.minutes)
        runCurrent()
        assertEquals("Manual · 14:30 · 1 min ago" to "Events synced: 240", vm.texts())
    }

    @Test
    fun everyResultHasItsWords() = runTest(dispatcher) {
        val vm = SyncRunViewModel(store, clock, TimeZone.UTC)
        backgroundScope.launch { vm.state.collect {} }
        val texts = Kind.entries.map {
            store.record(SyncRecord(now, SyncTrigger.AppOpened, SyncRunResult(it, events = 3, detail = "synthetic")))
            runCurrent()
            vm.texts()
        }
        assertEquals(setOf("App opened · 09:00 · just now"), texts.map { it.first }.toSet())
        assertEquals(
            listOf(
                "Events synced: 3",
                "Skipped: demo data",
                "Skipped: no ring paired",
                "Skipped: the ring link was busy",
                "Bluetooth permission missing",
                "Failed. Details: synthetic",
            ),
            texts.map { it.second },
        )
    }

    @Test
    fun backgroundRunsHaveTheirOwnLines() = runTest(dispatcher) {
        val vm = SyncRunViewModel(store, clock, TimeZone.UTC)
        backgroundScope.launch { vm.state.collect {} }
        store.record(SyncRecord(now, SyncTrigger.Manual, SyncRunResult(Kind.Synced, events = 1)))
        runCurrent()
        assertEquals(null to null, vm.backgroundTexts())

        val failed = SyncRunResult(Kind.Failed, detail = "synthetic")
        store.record(SyncRecord(now - 2.hours, SyncTrigger.Background, failed))
        runCurrent()
        val failure = "07:00 · 2 h ago" to "Failed. Details: synthetic"
        assertEquals(failure to null, vm.backgroundTexts(), "the same run isn't shown twice")

        store.record(SyncRecord(now - 1.hours, SyncTrigger.Background, SyncRunResult(Kind.Synced, events = 5)))
        store.record(SyncRecord(now, SyncTrigger.AppOpened, SyncRunResult(Kind.Synced, events = 0)))
        runCurrent()
        assertEquals(("08:00 · 1 h ago" to "Events synced: 5") to failure, vm.backgroundTexts())
        assertEquals("App opened · 09:00 · just now" to "Events synced: 0", vm.texts())
    }

    private fun SyncRunViewModel.content() = assertIs<SyncRunUiState.Content>(state.value)

    private fun SyncRunViewModel.texts() = content().last.texts()

    private fun SyncRunViewModel.backgroundTexts() = content().run { background?.texts() to failedBackground?.texts() }

    private fun SyncRunUiState.Run.texts() = title.english() to outcome.english()
}
