package emirkuljanin.one.ring.ui.today

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.data.SyncOutcome
import emirkuljanin.one.ring.core.data.SyncState
import emirkuljanin.one.ring.core.domain.model.ActivityDay
import emirkuljanin.one.ring.core.domain.model.CaloriesFor
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.settings.SyncTrigger
import emirkuljanin.one.ring.core.testing.FIXTURE_TODAY
import emirkuljanin.one.ring.core.testing.FakeSummaryRepository
import emirkuljanin.one.ring.core.testing.FakeSyncCoordinator
import emirkuljanin.one.ring.ui.components.NO_NIGHTS_YET
import emirkuljanin.one.ring.ui.components.ScoreCard
import emirkuljanin.one.ring.ui.components.UsualComparison
import emirkuljanin.one.ring.ui.components.english
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.today_estimated
import emirkuljanin.one.ring.ui.text.english
import emirkuljanin.one.ring.ui.text.uiText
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
import kotlinx.datetime.minus
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class TodayViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun night(date: LocalDate) = Night(
        wakeDate = date, startUnixS = 0, endUnixS = 0, inBedHours = 7.8, asleepMin = 432.0,
        efficiencyPct = 92.4, restingHrBpm = 51.6, hrvRmssdMs = 47.5, spo2Percent = 96.0,
    )

    private fun TestScope.viewModel(
        repo: FakeSummaryRepository,
        sync: FakeSyncCoordinator,
        ticks: Flow<Unit>,
        today: () -> LocalDate,
    ) = TodayViewModel(repo, sync, ticks, today).also { observe(it) }

    /** Stands for the screen: the state only runs while something collects it. */
    private fun TestScope.observe(vm: TodayViewModel) =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }

    @Test
    fun showsLastNightCard() = runTest(dispatcher) {
        val repo =
            FakeSummaryRepository(SummaryState.Ready(Summary(listOf(night(FIXTURE_TODAY)), null), fromDemo = false))
        val vm = viewModel(repo, FakeSyncCoordinator(), flowOf(Unit)) { FIXTURE_TODAY }
        advanceUntilIdle()

        val card = assertIs<TodayUiState.Content>(vm.state.value).lastNight
        assertEquals("Last night", card.title.english())
        assertEquals("7 h 12 min", card.asleep.english())
        assertEquals("7 h 48 min", card.inBed.english())
        assertEquals("92 %", card.efficiency.english())
        assertEquals(null, card.note)
        val estimated = night(FIXTURE_TODAY).copy(stagesEstimated = true).toCard(FIXTURE_TODAY)
        assertEquals("Estimated", estimated.note?.english())
        assertEquals(
            Triple(
                "Last night",
                "52 bpm" to "Not enough nights yet (0/5)",
                "48 ms" to "Not enough nights yet (0/5)",
            ),
            assertIs<TodayUiState.Content>(vm.state.value).heart.let {
                Triple(it.night.english(), it.restingHr.english(), it.hrv.english())
            },
        )
        assertEquals(
            "Last night" to ("96 %" to "Not enough nights yet (0/5)"),
            assertIs<TodayUiState.Content>(vm.state.value).spo2.let { it.night.english() to it.average.english() },
        )
        assertEquals(
            listOf("Nothing yet: sync your ring", "—", "—", null),
            assertIs<TodayUiState.Content>(vm.state.value).activity.english(),
        )
        assertEquals(0, repo.refreshCalls, "AppContainer does the first load, once")
    }

    @Test
    fun lastNightGetsItsDateAfterMidnight() = runTest(dispatcher) {
        var today = FIXTURE_TODAY
        val ticks = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
        val repo =
            FakeSummaryRepository(SummaryState.Ready(Summary(listOf(night(FIXTURE_TODAY)), null), fromDemo = false))
        val vm = viewModel(repo, FakeSyncCoordinator(), ticks) { today }
        advanceUntilIdle()

        today = LocalDate(2026, 12, 19)
        ticks.emit(Unit)
        advanceUntilIdle()

        val content = assertIs<TodayUiState.Content>(vm.state.value)
        assertEquals("Night to Fri 18 Dec", content.lastNight.title.english())
        assertEquals("Night to Fri 18 Dec", content.heart.night.english())
        assertEquals("Night to Fri 18 Dec", content.spo2.night.english())
    }

    @Test
    fun comingBackTheNextMorningReadsTheDateAgain() = runTest(dispatcher) {
        var today = FIXTURE_TODAY
        val oneTickPerVisit = flow {
            emit(Unit)
            awaitCancellation()
        }
        val repo =
            FakeSummaryRepository(SummaryState.Ready(Summary(listOf(night(FIXTURE_TODAY)), null), fromDemo = false))
        val vm = TodayViewModel(repo, FakeSyncCoordinator(), oneTickPerVisit) { today }
        assertIs<TodayUiState.Content>(vm.state.value, "no Loading in the first frame when the data is there")
        val visit = observe(vm)
        advanceUntilIdle()
        visit.cancel()
        advanceTimeBy(10.seconds)

        today = LocalDate(2026, 12, 19)
        observe(vm)
        advanceUntilIdle()

        assertEquals("Night to Fri 18 Dec", assertIs<TodayUiState.Content>(vm.state.value).lastNight.title.english())
    }

    @Test
    fun labelsAnOlderNightWithItsDate() {
        val older = night(LocalDate(2026, 12, 14))
        assertEquals("Night to Mon 14 Dec", older.toCard(FIXTURE_TODAY).title.english())
    }

    @Test
    fun notPairedIsAnExplainedEmptyState() = runTest(dispatcher) {
        val vm =
            viewModel(
                FakeSummaryRepository(SummaryState.NoData(NoDataReason.NotPaired)),
                FakeSyncCoordinator(),
                flowOf(Unit),
            ) {
                FIXTURE_TODAY
            }
        advanceUntilIdle()
        assertEquals(
            "Not paired yet: pair your ring on the Device tab",
            assertIs<TodayUiState.Empty>(vm.state.value).message.english(),
        )
    }

    @Test
    fun errorShowsRetryWhichRefreshesAgain() = runTest(dispatcher) {
        val repo = FakeSummaryRepository(SummaryState.Failed(RingError.Query("boom")))
        val vm = viewModel(repo, FakeSyncCoordinator(), flowOf(Unit)) { FIXTURE_TODAY }
        advanceUntilIdle()
        assertEquals(
            "Your data couldn't be read. Details: boom",
            assertIs<TodayUiState.Error>(vm.state.value).message.english(),
        )

        repo.nextRefresh =
            SummaryState.Ready(
                Summary(listOf(night(FIXTURE_TODAY.minus(DatePeriod(days = 1)))), null),
                fromDemo = false,
            )
        vm.retry()
        advanceUntilIdle()
        assertIs<TodayUiState.Content>(vm.state.value)
        assertEquals(1, repo.refreshCalls)
    }

    @Test
    fun pullToRefreshSyncsAndReloadsWhenTheSyncDidNotRun() = runTest(dispatcher) {
        val repo = FakeSummaryRepository(SummaryState.NoData(NoDataReason.NotPaired))
        val sync = FakeSyncCoordinator(outcome = SyncOutcome.Skipped(SyncOutcome.SkipReason.NotPaired))
        val vm = viewModel(repo, sync, flowOf(Unit)) { FIXTURE_TODAY }
        advanceUntilIdle()
        val before = repo.refreshCalls

        vm.refresh()
        advanceUntilIdle()

        assertEquals(listOf(SyncTrigger.Manual), sync.triggers)
        assertEquals(before + 1, repo.refreshCalls, "a skipped sync still reloads what's on disk")
    }

    @Test
    fun aSuccessfulSyncLeavesTheReloadToTheCoordinator() = runTest(dispatcher) {
        val repo = FakeSummaryRepository(SummaryState.NoData(NoDataReason.NotSynced))
        val vm = viewModel(repo, FakeSyncCoordinator(), flowOf(Unit)) { FIXTURE_TODAY }
        advanceUntilIdle()
        val before = repo.refreshCalls

        vm.refresh()
        advanceUntilIdle()

        assertEquals(before, repo.refreshCalls)
    }

    @Test
    fun refreshingFollowsTheSharedSyncState() = runTest(dispatcher) {
        val sync = FakeSyncCoordinator()
        val vm = viewModel(FakeSummaryRepository(SummaryState.Loading), sync, flowOf(Unit)) { FIXTURE_TODAY }

        sync.mutableState.value = SyncState(isSyncing = true)
        advanceUntilIdle()

        assertEquals(true, vm.isRefreshing.value)
    }

    @Test
    fun noMainSleepIsEmptyNotError() {
        val nap = night(FIXTURE_TODAY).copy(inBedHours = 0.5)
        val state = SummaryState.Ready(Summary(listOf(nap), null), fromDemo = false).toTodayUiState(FIXTURE_TODAY)
        assertEquals(TodayUiState.Empty(NO_NIGHTS_YET), state)
    }

    @Test
    fun todaysActivityShowsWithAndWithoutANight() {
        val day = ActivityDay(FIXTURE_TODAY, steps = 12_300, activeKcal = 410, totalKcal = 2_160, distanceM = 9_372.6)
        fun state(nights: List<Night>, caloriesFor: CaloriesFor = CaloriesFor.DefaultPerson) = SummaryState.Ready(
            Summary(nights, null, activityDays = listOf(day), caloriesFor = caloriesFor),
            fromDemo = false,
        )
            .toTodayUiState(FIXTURE_TODAY)

        val card = assertIs<TodayUiState.Content>(state(listOf(night(FIXTURE_TODAY)))).activity
        assertEquals(
            listOf("So far today", "12,300", "410 kcal", "Estimated, with calories for a man of 75 kg"),
            card.english(),
        )
        assertEquals(TodayUiState.Empty(NO_NIGHTS_YET, card), state(emptyList()), "no Motion before a day is over")

        val estimated = TodayUiState.Empty(NO_NIGHTS_YET, card.copy(note = uiText(Res.string.today_estimated)))
        assertEquals(estimated, state(emptyList(), CaloriesFor.User))
        assertEquals(estimated, state(emptyList(), CaloriesFor.Unknown))
    }

    @Test
    fun motionIsAboutTheLastFullDay() {
        fun days(vararg daysAgo: Int) = daysAgo.map {
            val date = FIXTURE_TODAY.minus(DatePeriod(days = it))
            ActivityDay(date, steps = 8_000, activeKcal = 400, totalKcal = 2_150, distanceM = 6_096.0)
        }
        fun motion(days: List<ActivityDay>, nights: List<Night> = listOf(night(FIXTURE_TODAY))) = when (
            val state = SummaryState.Ready(Summary(nights, null, activityDays = days), fromDemo = false)
                .toTodayUiState(FIXTURE_TODAY)
        ) {
            is TodayUiState.Content -> state.motion
            is TodayUiState.Empty -> state.motion
            else -> null
        }

        assertNull(motion(days(0)))
        assertEquals(
            listOf("Motion", "Yesterday", "—", "Not enough days yet (2/5)"),
            motion(days(3, 2, 1, 0))?.score?.english(),
        )
        // Nothing was synced today, so yesterday may have parts missing.
        assertEquals("Wed 16 Dec", motion(days(3, 2, 1))?.score?.date?.english())
        assertEquals("75", motion(days(7, 6, 5, 4, 3, 2, 1, 0), nights = emptyList())?.score?.score?.english())
        // The Activity tab goes back to the 5th, and this card points there.
        assertEquals("Sat 5 Dec", motion(days(14, 13, 0))?.score?.date?.english())
        assertEquals(LocalDate(2026, 12, 5), motion(days(14, 13, 0))?.day)
        assertNull(motion(days(15, 14, 0)))
    }

    @Test
    fun spo2SaysWhenTheRingStoppedMeasuringIt() {
        val nights = listOf(night(FIXTURE_TODAY).copy(spo2Percent = null))
        fun card(measurementOn: Boolean?) = assertIs<TodayUiState.Content>(
            SummaryState.Ready(Summary(nights, null, measurementOn), fromDemo = false).toTodayUiState(FIXTURE_TODAY),
        ).spo2.average

        assertEquals("—" to "Not measured lately", card(false).english())
        assertEquals("—" to "Not measured", card(null).english())
    }

    private fun ActivityCard.english(): List<String?> =
        listOf(subtitle.english(), steps.english(), activeKcal.english(), note?.english())
}
