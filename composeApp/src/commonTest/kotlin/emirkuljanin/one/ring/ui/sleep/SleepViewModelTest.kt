package emirkuljanin.one.ring.ui.sleep

import androidx.lifecycle.SavedStateHandle
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.domain.model.Hypnogram
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.SleepStage
import emirkuljanin.one.ring.core.domain.model.StageMinutes
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.testing.FakeSummaryRepository
import emirkuljanin.one.ring.ui.charts.labelStep
import emirkuljanin.one.ring.ui.components.restCard
import emirkuljanin.one.ring.ui.text.english
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class SleepViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val today = SleepPreviewData.today
    private val nights = SleepPreviewData.nights()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun daysAgo(days: Int): LocalDate = today.minus(DatePeriod(days = days))

    private fun ready(nights: List<Night>) = SummaryState.Ready(Summary(nights, null), fromDemo = false)

    private fun TestScope.viewModel(
        repo: FakeSummaryRepository,
        ticks: Flow<Unit> = flowOf(Unit),
        savedState: SavedStateHandle = SavedStateHandle(),
        today: () -> LocalDate = { this@SleepViewModelTest.today },
    ) = SleepViewModel(repo, savedState, TimeZone.UTC, ticks, today).also { observe(it) }

    /** Stands for the screen: the state only runs while something collects it. */
    private fun TestScope.observe(vm: SleepViewModel) =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }

    private fun SleepViewModel.content() = assertIs<SleepUiState.Content>(state.value)

    private fun content(nights: List<Night>, timeZone: TimeZone = TimeZone.UTC) =
        assertIs<SleepUiState.Content>(ready(nights).toSleepUiState(picked = null, today, timeZone))

    @Test
    fun opensOnLastNightWithItsTotals() = runTest(dispatcher) {
        val vm = viewModel(FakeSummaryRepository(ready(nights)))
        advanceUntilIdle()

        val content = vm.content()
        assertEquals("Last night", content.picker.selected.label.english())
        assertNull(content.picker.newer)
        val night = content.night
        // By hand: deep 65, light 245, REM 122 and awake 20 minutes make 452 in bed.
        assertEquals("7 h 12 min", night.asleep.english())
        assertEquals("7 h 32 min", night.inBed.english())
        assertEquals("96 %", night.efficiency.english())
        assertEquals("23:20" to "06:52", night.bedtime.english() to night.wakeTime.english())
        assertEquals(
            listOf(
                Triple(SleepStage.Deep, "1 h 5 min", "14 %"),
                Triple(SleepStage.Light, "4 h 5 min", "54 %"),
                Triple(SleepStage.Rem, "2 h 2 min", "27 %"),
                Triple(SleepStage.Awake, "0 h 20 min", "4 %"),
            ),
            night.stages.map { Triple(it.stage, it.duration.english(), it.share.english()) },
        )
        assertNull(night.note)
    }

    /** The same saved state in a new ViewModel: Android ended the app, and the user came back. */
    @Test
    fun aPickedNightIsRestoredAndTheNewestOneStillFollowsASync() = runTest(dispatcher) {
        val savedState = SavedStateHandle()
        val first = viewModel(FakeSummaryRepository(ready(nights)), savedState = savedState)
        first.select(daysAgo(1))
        advanceUntilIdle()
        val restored = viewModel(FakeSummaryRepository(ready(nights)), savedState = savedState)
        assertEquals(daysAgo(1), restored.content().picker.selected.date)

        first.select(today)
        advanceUntilIdle()
        val beforeTheSync = viewModel(FakeSummaryRepository(ready(nights.dropLast(1))), savedState = savedState)
        assertEquals(daysAgo(1), beforeTheSync.content().picker.selected.date, "no night today yet")
        val afterTheSync = viewModel(FakeSummaryRepository(ready(nights)), savedState = savedState)
        assertEquals(today, afterTheSync.content().picker.selected.date)
    }

    @Test
    fun theHypnogramCoversTheNightAndHasWholeHoursOnItsAxis() {
        val chart = content(nights).night.hypnogram!!

        assertEquals(15, chart.segments.size)
        assertEquals(0f, chart.segments.first().from)
        assertEquals(1f, chart.segments.last().to)
        assertEquals(listOf("00:00", "02:00", "04:00", "06:00"), chart.ticks.map { it.label })
        assertEquals(40f / 452f, chart.ticks.first().at, absoluteTolerance = 0.0001f)
        assertEquals(
            "Sleep stages from 23:20 to 06:52: Deep 1 h 5 min, Light 4 h 5 min, REM 2 h 2 min, Awake 0 h 20 min",
            chart.description.english(),
        )
    }

    @Test
    fun theAxisFollowsTheLocalClock() {
        val india = UtcOffset(hours = 5, minutes = 30).asTimeZone()
        val night = content(nights, india).night
        assertEquals("04:50" to "12:22", night.bedtime.english() to night.wakeTime.english())
        assertEquals(listOf("06:00", "08:00", "10:00", "12:00"), night.hypnogram!!.ticks.map { it.label })

        // Clocks go back from 03:00 to 02:00 that night: 8 hours look like 7, and the second 02:00 has no label.
        val berlin = TimeZone.of("Europe/Berlin")
        val start = LocalDateTime(2026, 10, 24, 23, 0).toInstant(berlin).epochSeconds
        val autumn = nights.last().copy(
            startUnixS = start,
            endUnixS = start + 8 * 3600,
            hypnogram = Hypnogram(start, List(960) { SleepStage.Light }),
        )
        val shown = content(listOf(autumn), berlin).night
        assertEquals("23:00" to "06:00", shown.bedtime.english() to shown.wakeTime.english())
        assertEquals(listOf("00:00", "02:00", "04:00", "06:00"), shown.hypnogram!!.ticks.map { it.label })
    }

    @Test
    fun theTrendEndsTodayWithGapsForMissingNights() {
        val trend = content(nights).trend

        assertEquals(daysAgo(13), trend.dates.first())
        assertEquals(today, trend.dates.last())
        assertEquals(listOf(8), trend.bars.bars.indices.filter { trend.bars.bars[it].values.isEmpty() })
        assertEquals(13, trend.bars.selected)
        assertEquals(listOf(65f / 60, 245f / 60, 122f / 60), trend.bars.bars.last().values)
        assertEquals(8f, trend.bars.max)
        assertEquals(listOf(0, 4, 8), trend.bars.gridlines)
        assertEquals(
            "Time asleep in the last 14 nights: 13 with data, from 7 h 12 min to 7 h 49 min",
            trend.bars.description.english(),
        )
    }

    @Test
    fun aPartlyStagedNightNeverPassesForAShortOne() {
        val content = assertIs<SleepUiState.Content>(SleepPreviewData.incomplete)

        assertEquals("—" to "—", content.night.asleep.english() to content.night.efficiency.english())
        assertEquals("Parts of this night have no sleep stage", content.night.note?.english())
        val bars = content.trend.bars.bars
        assertEquals(listOf(13), bars.indices.filter { bars[it].partial })
        assertEquals(
            "Time asleep in the last 14 nights: 11 with data, from 7 h 14 min to 7 h 49 min, and 1 with parts missing",
            content.trend.bars.description.english(),
        )
    }

    @Test
    fun aLongNightRaisesTheAxis() {
        val long = nights.last().copy(stageMinutes = StageMinutes(deep = 90.0, light = 400.0, rem = 120.0, awake = 5.0))
        assertEquals(11f, content(listOf(long)).trend.bars.max)
    }

    @Test
    fun pickingANightMovesTheDetailsAndTheMark() = runTest(dispatcher) {
        val vm = viewModel(FakeSummaryRepository(ready(nights)))
        advanceUntilIdle()

        vm.select(daysAgo(4))
        advanceUntilIdle()

        val content = vm.content()
        assertEquals("Night to Mon 14 Dec", content.picker.selected.label.english())
        assertEquals(daysAgo(3), content.picker.newer?.date)
        assertEquals(daysAgo(6), content.picker.older?.date, "the night without data is skipped")
        assertEquals(9, content.trend.bars.selected)

        vm.select(daysAgo(5)) // a gap in the chart
        advanceUntilIdle()
        assertEquals(daysAgo(4), vm.content().picker.selected.date)

        vm.select(daysAgo(19)) // before the chart starts
        advanceUntilIdle()
        assertNull(vm.content().trend.bars.selected)
        assertNull(vm.content().picker.older)
    }

    @Test
    fun aSyncMovesOnToTheNewNightUnlessAnotherOneIsPicked() = runTest(dispatcher) {
        val repo = FakeSummaryRepository(ready(nights.dropLast(1)), nextRefresh = ready(nights))
        val vm = viewModel(repo)
        advanceUntilIdle()
        vm.select(daysAgo(4))
        advanceUntilIdle()
        vm.select(daysAgo(1)) // back to the newest one so far
        advanceUntilIdle()

        repo.refresh()
        advanceUntilIdle()
        assertEquals(today, vm.content().picker.selected.date)

        vm.select(daysAgo(4))
        repo.nextRefresh = ready(nights.drop(1))
        repo.refresh()
        advanceUntilIdle()
        assertEquals(daysAgo(4), vm.content().picker.selected.date)

        repo.nextRefresh = ready(nights.filter { it.wakeDate != daysAgo(4) })
        repo.refresh()
        advanceUntilIdle()
        assertEquals(today, vm.content().picker.selected.date, "a night that's gone can't stay picked")
    }

    @Test
    fun midnightMovesTheTitleAndTheWindow() = runTest(dispatcher) {
        var now = today
        val ticks = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
        val vm = viewModel(FakeSummaryRepository(ready(nights)), ticks) { now }
        advanceUntilIdle()
        assertEquals("Last night", vm.content().picker.selected.label.english())

        now = LocalDate(2026, 12, 19)
        ticks.emit(Unit)
        advanceUntilIdle()

        assertEquals("Night to Fri 18 Dec", vm.content().picker.selected.label.english())
        assertEquals(now, vm.content().trend.dates.last())
        assertEquals(12, vm.content().trend.bars.selected)
    }

    @Test
    fun comingBackTheNextMorningReadsTheDateAgain() = runTest(dispatcher) {
        var now = today
        val oneTickPerVisit = flow {
            emit(Unit)
            awaitCancellation()
        }
        val vm =
            SleepViewModel(FakeSummaryRepository(ready(nights)), SavedStateHandle(), TimeZone.UTC, oneTickPerVisit) {
                now
            }
        assertEquals("Last night", vm.content().picker.selected.label.english(), "no Loading in the first frame")
        val visit = observe(vm)
        advanceUntilIdle()
        visit.cancel()
        advanceTimeBy(10.seconds)

        now = LocalDate(2026, 12, 19)
        observe(vm)
        advanceUntilIdle()

        assertEquals("Night to Fri 18 Dec", vm.content().picker.selected.label.english())
    }

    @Test
    fun onlyPartlyStagedNightsStillMakeSense() {
        val trend = content(listOf(SleepPreviewData.partlyStagedNight)).trend

        assertEquals("Time asleep in the last 14 nights: 1 with parts missing", trend.bars.description.english())
        assertNull(trend.emptyNote)
    }

    @Test
    fun missingStagesAreExplainedNotShownAsZero() {
        val noStages = nights.last().copy(hypnogram = null, stageMinutes = null, asleepMin = null)
        val night = content(listOf(noStages)).night
        assertEquals("—", night.asleep.english())
        assertNull(night.hypnogram)
        assertEquals(emptyList(), night.stages)
        assertEquals("No sleep stages for this night", night.note?.english())

        val sharesOnly = content(listOf(nights.last().copy(hypnogram = null))).night
        assertEquals("No stages over time for this night", sharesOnly.note?.english())
        assertEquals(4, sharesOnly.stages.size)
    }

    @Test
    fun estimatedStagesSaySo() {
        val ringStaged = content(nights).night
        assertNull(ringStaged.note)

        val estimated = content(listOf(nights.last().copy(stagesEstimated = true))).night
        assertEquals(
            "Estimated from heart rate, movement and the ring's asleep signal: it sent no sleep stages",
            estimated.note?.english(),
        )
        assertEquals(ringStaged.asleep, estimated.asleep)
    }

    @Test
    fun oldDataShowsItsNightAndAnEmptyTrend() {
        val old = nights.last().copy(wakeDate = daysAgo(30))
        val content = content(listOf(old))
        assertEquals("Night to Wed 18 Nov", content.picker.selected.label.english())
        assertEquals("No nights with sleep stages in the last 14", content.trend.bars.description.english())
        assertEquals("No nights with sleep stages in the last 14", content.trend.emptyNote?.english())
        assertNull(content(nights).trend.emptyNote)
        assertNull(content.trend.bars.selected)
    }

    @Test
    fun thePickerHoldsTheNewestSixtyNights() {
        val many = (69 downTo 0).map { nights.last().copy(wakeDate = daysAgo(it)) }
        val picker = content(many).picker
        assertEquals(60, picker.options.size)
        assertEquals(today, picker.options.first().date)
    }

    @Test
    fun napsAloneAreAnEmptyState() {
        val nap = nights.last().copy(inBedHours = 0.5)
        assertIs<SleepUiState.Empty>(ready(listOf(nap)).toSleepUiState(null, today, TimeZone.UTC))
    }

    @Test
    fun emptyAndErrorSayWhatToDo() = runTest(dispatcher) {
        val repo = FakeSummaryRepository(SummaryState.NoData(NoDataReason.NotSynced))
        val vm = viewModel(repo)
        advanceUntilIdle()
        assertEquals("No data yet: sync your ring", assertIs<SleepUiState.Empty>(vm.state.value).message.english())

        repo.nextRefresh = SummaryState.Failed(RingError.Query("boom"))
        vm.retry()
        advanceUntilIdle()
        assertEquals(
            "Your data couldn't be read. Details: boom",
            assertIs<SleepUiState.Error>(vm.state.value).message.english(),
        )
        assertEquals(1, repo.refreshCalls)
    }

    @Test
    fun wideLabelsAreThinnedOut() {
        assertEquals(1, labelStep(labelWidth = 20f, slotWidth = 24f))
        assertEquals(2, labelStep(labelWidth = 25f, slotWidth = 24f))
        assertEquals(3, labelStep(labelWidth = 70f, slotWidth = 24f))
        assertEquals(1, labelStep(labelWidth = 20f, slotWidth = 0f), "no width: must not loop forever")
    }

    @Test
    fun restIsForThePickedNightAndTheOnesBeforeIt() = runTest(dispatcher) {
        val viewModel =
            SleepViewModel(FakeSummaryRepository(ready(nights)), SavedStateHandle(), TimeZone.UTC, flowOf(Unit)) {
                today
            }
        backgroundScope.launch { viewModel.state.collect {} }
        advanceUntilIdle()
        val content = { assertIs<SleepUiState.Content>(viewModel.state.value) }
        assertEquals(restCard(nights, null, date = null), content().rest)

        viewModel.select(daysAgo(3))
        advanceUntilIdle()
        val upToIt = nights.filter { it.wakeDate <= daysAgo(3) }
        assertEquals(restCard(upToIt, null, date = null, isNewest = false), content().rest)

        // The oldest night has none before it, and never will.
        viewModel.select(daysAgo(19))
        advanceUntilIdle()
        assertEquals("Not enough nights before it (0/5)", content().rest.explanation.english())
    }

    @Test
    fun theTemperatureIsForThePickedNight() = runTest(dispatcher) {
        val vm = viewModel(FakeSummaryRepository(ready(nights)))
        advanceUntilIdle()
        assertEquals(temperatureTrend(nights, nights, today), vm.content().temperature)

        vm.select(daysAgo(3))
        advanceUntilIdle()
        assertEquals("Night to Tue 15 Dec", vm.content().temperature.night.english())
        val upToIt = nights.filter { it.wakeDate <= daysAgo(3) }
        assertEquals(temperatureTrend(nights, upToIt, today), vm.content().temperature)
    }

    @Test
    fun restUsesTheUsersOwnSleepNeed() = runTest(dispatcher) {
        val summary = SummaryState.Ready(Summary(nights, null, sleepNeedHours = 9.0), fromDemo = false)
        val viewModel =
            SleepViewModel(FakeSummaryRepository(summary), SavedStateHandle(), TimeZone.UTC, flowOf(Unit)) { today }
        val rest = assertIs<SleepUiState.Content>(viewModel.state.value).rest
        assertEquals(
            "7 h 12 min of 9 h 0 min needed",
            rest.movers.single {
                it.name.english() == "Time asleep"
            }.detail.english(),
        )
    }
}
