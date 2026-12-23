package emirkuljanin.one.ring.ui.activity

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.domain.model.ActivityDay
import emirkuljanin.one.ring.core.domain.model.CaloriesFor
import emirkuljanin.one.ring.core.testing.FakeSummaryRepository
import emirkuljanin.one.ring.ui.components.ScoreCard
import emirkuljanin.one.ring.ui.components.motionCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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

@OptIn(ExperimentalCoroutinesApi::class)
class ActivityViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val ticks = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
    private var today = ActivityPreviewData.today

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun ready(days: List<ActivityDay>) = SummaryState.Ready(ActivityPreviewData.summary(days), fromDemo = false)

    private fun TestScope.observed(repo: FakeSummaryRepository) = ActivityViewModel(repo, ticks) { today }.also { vm ->
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
    }

    private fun ActivityViewModel.content() = assertIs<ActivityUiState.Content>(state.value)

    private fun content(days: List<ActivityDay>) =
        assertIs<ActivityUiState.Content>(ready(days).toActivityUiState(null, ActivityPreviewData.today))

    @Test
    fun showsTodayInTheFirstFrameAlsoWithoutAnyNight() = runTest(dispatcher) {
        val content = ActivityViewModel(FakeSummaryRepository(ready(ActivityPreviewData.days())), ticks) {
            today
        }.content()

        assertEquals("Today", content.picker.selected.label)
        assertEquals(
            listOf("5,200", "420 kcal", "2,170 kcal", "4.0 km", FOR_THE_DEFAULT_PERSON),
            with(content.day) { listOf(steps, activeKcal, totalKcal, distance, note) },
        )
    }

    @Test
    fun saysWhoseCaloriesTheyAre() {
        fun note(caloriesFor: CaloriesFor) = activityContent(
            ActivityPreviewData.summary(ActivityPreviewData.days(), caloriesFor),
            picked = null,
            ActivityPreviewData.today,
        ).day.note

        assertEquals(FOR_YOU, note(CaloriesFor.User))
        assertEquals(FOR_THE_DEFAULT_PERSON, note(CaloriesFor.DefaultPerson))
        assertEquals(FOR_AN_UNKNOWN_PERSON, note(CaloriesFor.Unknown))
    }

    @Test
    fun picksADayAndComesBackToToday() = runTest(dispatcher) {
        val vm = observed(FakeSummaryRepository(ready(ActivityPreviewData.days())))
        vm.select(LocalDate(2026, 12, 17))
        advanceUntilIdle()
        assertEquals("Thu 17 Dec", vm.content().picker.selected.label)
        assertEquals("6,900", vm.content().day.steps)
        assertEquals(12, vm.content().trend.bars.selected)

        vm.select(LocalDate(2026, 12, 13))
        advanceUntilIdle()
        assertEquals("—", vm.content().day.steps)
        assertEquals("No activity for this day", vm.content().day.note)
        assertNull(vm.content().day.byHour)

        vm.select(today)
        today = LocalDate(2026, 12, 19)
        ticks.emit(Unit)
        advanceUntilIdle()
        assertEquals("Today", vm.content().picker.selected.label, "today moves on at midnight")
        assertEquals("No activity for today yet: sync your ring", vm.content().day.note)
    }

    @Test
    fun motionFollowsThePickedDay() = runTest(dispatcher) {
        val vm = observed(FakeSummaryRepository(ready(ActivityPreviewData.days())))
        advanceUntilIdle()
        assertEquals(
            ScoreCard("Motion", null, "—", "Needs data from a later day, to be sure this one is complete"),
            vm.content().motion,
        )

        vm.select(LocalDate(2026, 12, 17))
        advanceUntilIdle()
        assertEquals(motionCard(ActivityPreviewData.days(), LocalDate(2026, 12, 17), null), vm.content().motion)

        vm.select(LocalDate(2026, 12, 13)) // the day without data
        advanceUntilIdle()
        assertEquals("Too little was measured that day", vm.content().motion.explanation)
    }

    @Test
    fun aPickedDayThatLeftTheWindowFallsBackToToday() = runTest(dispatcher) {
        val vm = observed(FakeSummaryRepository(ready(ActivityPreviewData.days())))
        vm.select(LocalDate(2026, 12, 5))
        advanceUntilIdle()
        assertEquals("Sat 5 Dec", vm.content().picker.selected.label)

        today = LocalDate(2026, 12, 19)
        ticks.emit(Unit)
        advanceUntilIdle()
        assertEquals("Today", vm.content().picker.selected.label)
    }

    @Test
    fun emptyErrorAndRetry() = runTest(dispatcher) {
        val repo = FakeSummaryRepository(SummaryState.NoData(NoDataReason.NotPaired))
        val vm = observed(repo)
        advanceUntilIdle()
        assertEquals(ActivityUiState.Empty("Not paired yet: pair your ring on the Device tab"), vm.state.value)

        repo.nextRefresh = SummaryState.Failed(RingError.Query("boom"))
        vm.retry()
        advanceUntilIdle()
        assertEquals(ActivityUiState.Error("boom"), vm.state.value)

        repo.nextRefresh = ready(emptyList())
        vm.retry()
        advanceUntilIdle()
        assertEquals(ActivityUiState.Empty("No activity yet: wear your ring, then sync"), vm.state.value)
    }

    @Test
    fun theTrendKeepsGapsAndDescribesItself() {
        val trend = content(ActivityPreviewData.days()).trend

        assertEquals(LocalDate(2026, 12, 5), trend.dates.first())
        assertEquals(emptyList(), trend.bars.bars[8].values, "a gap, not a zero")
        assertEquals(listOf(0, 5_000, 10_000, 15_000), trend.bars.gridlines)
        assertEquals("Steps in the last 14 days: 13 with data, from 5,200 to 11,100", trend.bars.description)
    }

    @Test
    fun onlyOldDaysLeaveANoteInsteadOfAChart() {
        val content = content(listOf(ActivityPreviewData.day(30)))

        assertEquals("No steps in the last 14 days", content.trend.emptyNote)
        assertEquals("—", content.day.steps)
    }

    @Test
    fun aQuietDayLooksQuiet() {
        fun axis(steps: Int) = content(listOf(ActivityPreviewData.day(0, steps))).trend.bars.max

        assertEquals(1_000f, axis(0))
        assertEquals(1_000f, axis(100))
    }

    @Test
    fun theHoursShowWhenMovementHappened() {
        val hours = assertNotNull(content(ActivityPreviewData.days()).day.byHour)

        assertEquals(24, hours.bars.size)
        assertEquals(setOf(0, 6, 12, 18), hours.labelled)
        assertEquals(4f, hours.max)
        assertEquals("Movement by the hour: 16 hours with movement, the most from 18:00", hours.description)

        val still = ActivityPreviewData.day(0).copy(intensityByHour = List(24) { 0.0 })
        assertNull(content(listOf(still)).day.byHour, "no empty chart")
    }
}
