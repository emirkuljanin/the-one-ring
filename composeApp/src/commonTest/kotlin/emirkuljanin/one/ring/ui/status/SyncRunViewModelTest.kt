package emirkuljanin.one.ring.ui.status

import emirkuljanin.one.ring.core.settings.SyncRecord
import emirkuljanin.one.ring.core.testing.FakeSyncStatusStore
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

        store.record(SyncRecord(now - 3.hours, "Background", "Skipped: demo data"))
        runCurrent()
        assertEquals(SyncRunUiState.Content("Background · 11:30 · 3 h ago", "Skipped: demo data"), vm.state.value)

        store.record(SyncRecord(now, "Manual", "Synced 240 events"))
        now += 1.minutes
        advanceTimeBy(1.minutes)
        runCurrent()
        assertEquals(SyncRunUiState.Content("Manual · 14:30 · 1 min ago", "Synced 240 events"), vm.state.value)
    }
}
