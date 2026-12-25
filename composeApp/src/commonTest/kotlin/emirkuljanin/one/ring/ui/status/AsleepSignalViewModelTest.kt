package emirkuljanin.one.ring.ui.status

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.domain.model.AsleepSignal
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.testing.FakeSummaryRepository
import emirkuljanin.one.ring.ui.text.english
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
class AsleepSignalViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun ready(vararg signal: AsleepSignal) =
        SummaryState.Ready(Summary(emptyList(), null, null, asleepSignal = signal.toList()), fromDemo = false)

    private fun state(summary: SummaryState) = AsleepSignalViewModel(FakeSummaryRepository(summary)).state.value

    private fun rows(summary: SummaryState) = assertIs<AsleepSignalUiState.Content>(state(summary)).rows
        .map { it.name.english() to it.details.english() }

    @Test
    fun everyValueHasARowAlsoOneThatNeverCame() {
        assertEquals(
            listOf(
                "Awake (0)" to "Readings: 5,200 · 63 bpm · movement 6.8",
                "Asleep (1)" to "Readings: 42,600 · 52 bpm · movement 0.6",
                "Meaning unknown (2)" to "Never sent",
            ),
            rows(ready(AsleepSignal(0, 5_200, 63.4, 6.84), AsleepSignal(1, 42_600, 52.1, 0.6))),
        )
    }

    @Test
    fun aMissingAverageIsADash() {
        assertEquals("Readings: 3 · — · movement —", rows(ready(AsleepSignal(2, 3))).last().second)
    }

    @Test
    fun withoutReadingsItIsEmpty() {
        assertEquals(AsleepSignalUiState.Loading, state(SummaryState.Loading))
        assertEquals(AsleepSignalUiState.Empty, state(ready()))
        assertEquals(AsleepSignalUiState.Empty, state(SummaryState.NoData(NoDataReason.NotSynced)))
    }

    @Test
    fun aFailureIsNotCalledEmpty() {
        assertEquals(AsleepSignalUiState.Unreadable, state(SummaryState.Failed(RingError.Query("disk"))))
        val onlyThisFailed = Summary(emptyList(), null, null, asleepSignal = null)
        assertEquals(AsleepSignalUiState.Unreadable, state(SummaryState.Ready(onlyThisFailed, fromDemo = false)))
    }

    @Test
    fun newDataShowsAtOnce() = runTest(dispatcher) {
        val repository = FakeSummaryRepository(ready(), nextRefresh = ready(AsleepSignal(1, 7)))
        val vm = AsleepSignalViewModel(repository)
        backgroundScope.launch { vm.state.collect {} }
        runCurrent()
        assertEquals(AsleepSignalUiState.Empty, vm.state.value)

        repository.refresh()
        runCurrent()
        assertIs<AsleepSignalUiState.Content>(vm.state.value)
    }
}
