package emirkuljanin.one.ring.ui.status

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.domain.model.AsleepSignal
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.testing.FakeAsleepSignalRepository
import emirkuljanin.one.ring.core.testing.FakeSummaryRepository
import emirkuljanin.one.ring.ui.text.english
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class AsleepSignalViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val counts = FakeAsleepSignalRepository()

    /** Which source the counts are read from right now. */
    private var isDemo = false

    private fun ready(fromDemo: Boolean = false, generatedAtS: Long = 0) = SummaryState.Ready(
        Summary(emptyList(), generatedAt = Instant.fromEpochSeconds(generatedAtS)),
        fromDemo,
    )

    private fun TestScope.observed(repository: FakeSummaryRepository): AsleepSignalViewModel {
        val vm = AsleepSignalViewModel(repository, counts) { isDemo }
        backgroundScope.launch { vm.state.collect {} }
        runCurrent()
        return vm
    }

    private fun TestScope.shown(summary: SummaryState) = observed(FakeSummaryRepository(summary)).state.value

    private fun AsleepSignalUiState.rows() =
        assertIs<AsleepSignalUiState.Content>(this).rows.map { it.name.english() to it.details.english() }

    @Test
    fun everyValueHasARowAlsoOneThatNeverCame() = runTest(dispatcher) {
        counts.result = Result.success(listOf(AsleepSignal(0, 5_200, 63.4, 6.84), AsleepSignal(1, 42_600, 52.1, 0.6)))

        assertEquals(
            listOf(
                "Awake (0)" to "Readings: 5,200 · 63 bpm · movement 6.8",
                "Asleep (1)" to "Readings: 42,600 · 52 bpm · movement 0.6",
                "Meaning unknown (2)" to "Never sent",
            ),
            shown(ready()).rows(),
        )
    }

    @Test
    fun aMissingAverageIsADash() = runTest(dispatcher) {
        counts.result = Result.success(listOf(AsleepSignal(2, 3)))

        assertEquals("Readings: 3 · — · movement —", shown(ready()).rows().last().second)
    }

    @Test
    fun withoutADatabaseNothingIsCounted() = runTest(dispatcher) {
        assertEquals(AsleepSignalUiState.Loading, shown(SummaryState.Loading))
        assertEquals(AsleepSignalUiState.Empty, shown(SummaryState.NoData(NoDataReason.NotSynced)))
        assertEquals(AsleepSignalUiState.Unreadable, shown(SummaryState.Failed(RingError.Query("disk"))))
        assertEquals(0, counts.calls)
    }

    @Test
    fun aFailureIsNotCalledEmpty() = runTest(dispatcher) {
        assertEquals(AsleepSignalUiState.Empty, shown(ready()))

        counts.result = Result.failure(RingError.Query("disk"))
        assertEquals(AsleepSignalUiState.Unreadable, shown(ready()))
    }

    /** What the query of its own is for: a refresh costs nothing while nobody looks. */
    @Test
    fun itOnlyCountsWhileTheCardIsOnScreen() = runTest(dispatcher) {
        val repository = FakeSummaryRepository(ready(), nextRefresh = ready(generatedAtS = 1))
        val vm = AsleepSignalViewModel(repository, counts) { isDemo }
        repository.refresh()
        runCurrent()
        assertEquals(0, counts.calls)

        val visit = backgroundScope.launch { vm.state.collect {} }
        runCurrent()
        assertEquals(1, counts.calls)

        visit.cancel()
        advanceTimeBy(1.minutes)
        repository.nextRefresh = ready(generatedAtS = 2)
        repository.refresh()
        advanceTimeBy(1.minutes)
        assertEquals(1, counts.calls)
    }

    @Test
    fun aSyncCountsAgainAndTheOldCountsStayMeanwhile() = runTest(dispatcher) {
        counts.result = Result.success(listOf(AsleepSignal(1, 7)))
        val repository = FakeSummaryRepository(ready(), nextRefresh = ready(generatedAtS = 1))
        val vm = observed(repository)
        val gate = CompletableDeferred<Unit>()
        counts.gate = gate
        counts.result = Result.success(listOf(AsleepSignal(1, 8)))

        repository.refresh()
        runCurrent()
        assertEquals("Readings: 7 · — · movement —", vm.state.value.rows()[1].second)

        gate.complete(Unit)
        runCurrent()
        assertEquals("Readings: 8 · — · movement —", vm.state.value.rows()[1].second)
    }

    @Test
    fun aNewerSummaryDropsACountThatIsStillRunning() = runTest(dispatcher) {
        val repository = FakeSummaryRepository(ready(), nextRefresh = ready(generatedAtS = 1))
        val older = CompletableDeferred<Unit>()
        counts.gate = older
        counts.result = Result.success(listOf(AsleepSignal(1, 7)))
        val vm = observed(repository)

        val newer = CompletableDeferred<Unit>()
        counts.gate = newer
        counts.result = Result.success(listOf(AsleepSignal(1, 8)))
        repository.refresh()
        runCurrent()
        older.complete(Unit)
        runCurrent()
        assertEquals(2, counts.calls)
        assertEquals(AsleepSignalUiState.Loading, vm.state.value)

        newer.complete(Unit)
        runCurrent()
        assertEquals("Readings: 8 · — · movement —", vm.state.value.rows()[1].second)
    }

    @Test
    fun madeUpCountsNeverPassForRealOnes() = runTest(dispatcher) {
        counts.result = Result.success(listOf(AsleepSignal(1, 42_600)))
        isDemo = true
        val repository = FakeSummaryRepository(ready(fromDemo = true), nextRefresh = ready(fromDemo = false))
        val vm = observed(repository)
        assertIs<AsleepSignalUiState.Content>(vm.state.value)

        isDemo = false
        val gate = CompletableDeferred<Unit>()
        counts.gate = gate
        repository.refresh()
        runCurrent()
        assertEquals(AsleepSignalUiState.Loading, vm.state.value)

        // Switched back while the real ones were read: that answer belongs to neither.
        isDemo = true
        gate.complete(Unit)
        runCurrent()
        assertEquals(AsleepSignalUiState.Loading, vm.state.value)
    }
}
