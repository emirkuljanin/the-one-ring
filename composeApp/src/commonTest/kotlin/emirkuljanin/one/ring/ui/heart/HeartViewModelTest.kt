package emirkuljanin.one.ring.ui.heart

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.testing.FakeHeartRateRepository
import emirkuljanin.one.ring.core.testing.FakeSummaryRepository
import emirkuljanin.one.ring.ui.components.UsualComparison
import emirkuljanin.one.ring.ui.components.english
import emirkuljanin.one.ring.ui.text.english
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class HeartViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val ticks = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
    private val hours = FakeHeartRateRepository(Result.success(HeartPreviewData.hours()))
    private var today = HeartPreviewData.today
    private var isDemo: Boolean? = true

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun ready(nights: List<Night>, fromDemo: Boolean = true) =
        SummaryState.Ready(Summary(nights, null), fromDemo)

    private fun TestScope.viewModel(repo: FakeSummaryRepository) = HeartViewModel(repo, hours, {
        isDemo
    }, ticks) { today }
        .also { vm -> backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} } }

    private fun HeartViewModel.content() = assertIs<HeartUiState.Content>(state.value)

    private fun content(nights: List<Night>) =
        assertIs<HeartUiState.Content>(ready(nights).toHeartUiState(HeartPreviewData.today, loadingHours))

    @Test
    fun showsTheNightsThenTheHours() = runTest(dispatcher) {
        val vm =
            HeartViewModel(FakeSummaryRepository(ready(HeartPreviewData.nights())), hours, { isDemo }, ticks) { today }
        assertEquals("Loading…", vm.content().today.note?.english(), "the nights are there before anything collects")

        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        advanceUntilIdle()

        val chart = assertNotNull(vm.content().today.chart)
        assertEquals("Heart rate today by the hour: 14 with data, from 46 to 101 bpm", chart.description.english())
        assertEquals(24, chart.bars.size)
        assertEquals(listOf(11) + (15..23), chart.bars.indices.filter { chart.bars[it] == null })
        assertEquals(listOf(today), hours.dates)
    }

    @Test
    fun midnightMovesTheWindowAndAsksForTheNewDay() = runTest(dispatcher) {
        val vm = viewModel(FakeSummaryRepository(ready(HeartPreviewData.nights())))
        advanceUntilIdle()
        assertEquals("Last night", vm.content().night.english())

        today = LocalDate(2026, 12, 19)
        ticks.emit(Unit)
        advanceUntilIdle()

        assertEquals("Night to Fri 18 Dec", vm.content().night.english())
        assertEquals("19", vm.content().restingHr.chart?.points?.last()?.label)
        assertEquals(LocalDate(2026, 12, 19), hours.dates.last())
    }

    @Test
    fun aSyncReloadsTheHours() = runTest(dispatcher) {
        val repo = FakeSummaryRepository(ready(HeartPreviewData.nights().dropLast(1)), ready(HeartPreviewData.nights()))
        val vm = viewModel(repo)
        advanceUntilIdle()

        vm.retry()
        advanceUntilIdle()

        assertEquals(2, hours.dates.size)
        assertEquals("Last night", vm.content().night.english())
    }

    @Test
    fun newNightsDoNotWaitForARunningQuery() = runTest(dispatcher) {
        val repo = FakeSummaryRepository(ready(HeartPreviewData.nights().dropLast(1)), ready(HeartPreviewData.nights()))
        val gate = CompletableDeferred<Unit>().also { hours.gate = it }
        val vm = viewModel(repo)
        advanceUntilIdle()

        vm.retry()
        advanceUntilIdle()
        assertEquals("Last night", vm.content().night.english())
        assertEquals("Loading…", vm.content().today.note?.english())

        gate.complete(Unit)
        advanceUntilIdle()
        assertNotNull(vm.content().today.chart)
        assertEquals(2, hours.dates.size, "the first answer is older than the new summary")
    }

    @Test
    fun anAnswerOlderThanTheSummaryIsNeverShown() = runTest(dispatcher) {
        val repo = FakeSummaryRepository(ready(HeartPreviewData.nights().dropLast(1)), ready(HeartPreviewData.nights()))
        val gate = CompletableDeferred<Unit>().also { hours.gate = it }
        hours.result = Result.success(HeartPreviewData.hours().take(3))
        val vm = viewModel(repo)
        val shown = mutableListOf<Int?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.state.collect { state ->
                shown += (state as HeartUiState.Content).today.chart?.bars?.count { it != null }
            }
        }
        advanceUntilIdle()

        hours.result = Result.success(HeartPreviewData.hours())
        vm.retry()
        advanceUntilIdle()
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf(null, 14), shown.distinct())
    }

    @Test
    fun comingBackShowsTheOldChartAndNewNightsAtOnce() = runTest(dispatcher) {
        val repo = FakeSummaryRepository(ready(HeartPreviewData.nights().dropLast(1)), ready(HeartPreviewData.nights()))
        val vm = HeartViewModel(repo, hours, { isDemo }, ticks) { today }
        fun visit() = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        val first = visit()
        advanceUntilIdle()
        val chart = assertNotNull(vm.content().today.chart)

        // Away while a query runs that outlasts every stop delay, and a sync brings a new night.
        val gate = CompletableDeferred<Unit>().also { hours.gate = it }
        repo.nextRefresh = ready(HeartPreviewData.nights().dropLast(2))
        vm.retry()
        advanceUntilIdle()
        first.cancel()
        advanceTimeBy(1.minutes)
        repo.nextRefresh = ready(HeartPreviewData.nights())
        vm.retry()
        advanceUntilIdle()

        visit()
        advanceUntilIdle()
        assertEquals("Last night", vm.content().night.english())
        assertEquals(chart, vm.content().today.chart)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(3, hours.dates.size, "coming back reads the hours again")
    }

    @Test
    fun theChartStaysWhileTheSameDayIsReadAgain() = runTest(dispatcher) {
        val repo = FakeSummaryRepository(ready(HeartPreviewData.nights().dropLast(1)), ready(HeartPreviewData.nights()))
        val vm = viewModel(repo)
        advanceUntilIdle()
        val before = assertNotNull(vm.content().today.chart)

        val gate = CompletableDeferred<Unit>().also { hours.gate = it }
        hours.result = Result.success(HeartPreviewData.hours().take(3))
        vm.retry()
        advanceUntilIdle()
        assertEquals(before, vm.content().today.chart)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(3, vm.content().today.chart?.bars?.count { it != null })
    }

    @Test
    fun demoHoursNeverShowNextToRealNights() = runTest(dispatcher) {
        val repo = FakeSummaryRepository(ready(HeartPreviewData.nights().dropLast(1)), ready(HeartPreviewData.nights()))
        val vm = viewModel(repo)
        advanceUntilIdle()

        hours.gate = CompletableDeferred()
        isDemo = false
        repo.nextRefresh = ready(HeartPreviewData.nights(), fromDemo = false)
        vm.retry()
        advanceUntilIdle()

        assertEquals("Loading…", vm.content().today.note?.english())
        hours.gate?.complete(Unit)
    }

    @Test
    fun nightsOfTheOldSourceGetNoHoursOfTheNewOne() = runTest(dispatcher) {
        // The switch is on already, but the real nights are still on screen: their reload is waiting.
        val vm = viewModel(FakeSummaryRepository(ready(HeartPreviewData.nights(), fromDemo = false)))
        advanceUntilIdle()

        assertEquals("Loading…", vm.content().today.note?.english())
        assertEquals(emptyList(), hours.dates)
    }

    @Test
    fun aSwitchDuringTheQueryDropsItsAnswer() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>().also { hours.gate = it }
        val vm = viewModel(FakeSummaryRepository(ready(HeartPreviewData.nights())))
        advanceUntilIdle()

        isDemo = false
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals("Loading…", vm.content().today.note?.english())
    }

    @Test
    fun failingHoursKeepTheNights() = runTest(dispatcher) {
        hours.result = Result.failure(RingError.Query("boom"))
        val vm = viewModel(FakeSummaryRepository(ready(HeartPreviewData.nights())))
        advanceUntilIdle()

        assertEquals("Couldn't read today's heart rate", vm.content().today.note?.english())
        assertNotNull(vm.content().restingHr.chart)
    }

    @Test
    fun emptyAndErrorDoNotAskForHours() = runTest(dispatcher) {
        val repo = FakeSummaryRepository(SummaryState.NoData(NoDataReason.NotPaired))
        val vm = viewModel(repo)
        advanceUntilIdle()
        assertEquals(
            "Not paired yet: pair your ring on the Device tab",
            assertIs<HeartUiState.Empty>(vm.state.value).message.english(),
        )

        repo.nextRefresh = SummaryState.Failed(RingError.Query("boom"))
        vm.retry()
        advanceUntilIdle()
        assertEquals(
            "Your data couldn't be read. Details: boom",
            assertIs<HeartUiState.Error>(vm.state.value).message.english(),
        )
        assertEquals(emptyList(), hours.dates)
    }

    @Test
    fun comparesTheNewestNightWithTheOnesBefore() {
        // 20 nights at 50 bpm and 60 ms, then one at 53 bpm and 52 ms.
        val before = (1..20).map { HeartPreviewData.night(it, restingHr = 50.0, hrv = 60.0) }.reversed()
        val content = content(before + HeartPreviewData.night(0, restingHr = 53.0, hrv = 52.0))

        assertEquals("53 bpm" to "+3 bpm vs usual", content.restingHr.latest.english())
        assertEquals("52 ms" to "−8 ms vs usual", content.hrv.latest.english())
        assertEquals(49f..51f, content.restingHr.chart?.points?.last()?.band)
        assertEquals("Same as usual", content(before).restingHr.latest.comparison.english())
    }

    @Test
    fun halfABeatAboveAndBelowReadTheSame() {
        // 14 nights, half at 50 and half at 51: the median is 50.5.
        val before = (1..14).map { HeartPreviewData.night(it, restingHr = 50.0 + it % 2) }.reversed()
        fun tonight(bpm: Double) =
            content(before + HeartPreviewData.night(0, restingHr = bpm)).restingHr.latest.comparison

        assertEquals("+1 bpm vs usual", tonight(51.0).english())
        assertEquals("−1 bpm vs usual", tonight(50.0).english())
    }

    @Test
    fun fewNightsHaveALineButNoRange() {
        val content = content(HeartPreviewData.nights().takeLast(4))

        assertEquals("Not enough nights yet (3/5)", content.restingHr.latest.comparison.english())
        assertEquals(false, content.restingHr.hasBand)
        assertNotNull(content.restingHr.chart)
    }

    @Test
    fun unmeasuredValuesSaySo() {
        val content = content(listOf(HeartPreviewData.night(0, restingHr = null, hrv = 45.0)))

        assertEquals("—" to "Not measured", content.restingHr.latest.english())
        assertNull(content.restingHr.chart)
        assertEquals("No values in the last 30 nights", content.restingHr.note?.english())
        assertNull(content.hrv.note)
        assertNotNull(content.hrv.chart)
    }

    @Test
    fun missingNightsBreakTheLine() {
        val points = assertNotNull(content(HeartPreviewData.nights()).hrv.chart).points
        assertEquals(30, points.size)
        assertEquals(listOf(19, 20), points.indices.filter { points[it].value == null })
    }
}
