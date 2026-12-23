package emirkuljanin.one.ring.ui.spo2

import emirkuljanin.one.ring.core.Measurements
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.model.TimedValue
import emirkuljanin.one.ring.core.settings.RingSettings
import emirkuljanin.one.ring.core.testing.FakeSummaryRepository
import emirkuljanin.one.ring.ui.components.NO_NIGHTS_YET
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.english
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class Spo2ViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val ticks = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
    private val settings = MutableStateFlow(RingSettings())
    private var today = Spo2PreviewData.today

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun ready(nights: List<Night>, measurementOn: Boolean? = true) =
        SummaryState.Ready(Summary(nights, null, measurementOn), fromDemo = false)

    private fun TestScope.observed(repo: FakeSummaryRepository) =
        Spo2ViewModel(repo, settings, TimeZone.UTC, ticks) { today }.also { vm ->
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
        }

    private fun Spo2ViewModel.content() = assertIs<Spo2UiState.Content>(state.value)

    private fun content(nights: List<Night>, measurementOn: Boolean? = true) =
        assertIs<Spo2UiState.Content>(ready(nights, measurementOn).toSpo2UiState(Spo2PreviewData.today, TimeZone.UTC))

    @Test
    fun showsTheNewestNightInTheFirstFrameAndItsDateAfterMidnight() = runTest(dispatcher) {
        val repo = FakeSummaryRepository(ready(Spo2PreviewData.nights()))
        assertEquals(
            "Last night",
            Spo2ViewModel(repo, settings, TimeZone.UTC, ticks) {
                today
            }.content().night.english(),
        )

        val vm = observed(repo)
        today = LocalDate(2026, 12, 19)
        ticks.emit(Unit)
        advanceUntilIdle()

        assertEquals("Night to Fri 18 Dec", vm.content().night.english())
        assertEquals("19", vm.content().trend.chart?.points?.last()?.label)
    }

    @Test
    fun emptyErrorAndRetry() = runTest(dispatcher) {
        val repo = FakeSummaryRepository(SummaryState.NoData(NoDataReason.NotPaired))
        val vm = observed(repo)
        advanceUntilIdle()
        assertEquals(
            "Not paired yet: pair your ring on the Device tab",
            assertIs<Spo2UiState.Empty>(vm.state.value).message.english(),
        )

        repo.nextRefresh = SummaryState.Failed(RingError.Query("boom"))
        vm.retry()
        advanceUntilIdle()
        assertEquals(
            "Your data couldn't be read. Details: boom",
            assertIs<Spo2UiState.Error>(vm.state.value).message.english(),
        )
    }

    @Test
    fun napsAloneAreAnEmptyState() {
        val nap = Spo2PreviewData.night(0).copy(inBedHours = 0.5)

        assertEquals(
            Spo2UiState.Empty(NO_NIGHTS_YET),
            ready(listOf(nap)).toSpo2UiState(Spo2PreviewData.today, TimeZone.UTC),
        )
    }

    @Test
    fun comparesTheAverageWithEarlierNights() {
        val before = (1..14).map { Spo2PreviewData.night(it, average = 97.0) }.reversed()
        val content = content(before + Spo2PreviewData.night(0, average = 95.0))

        assertEquals("95 %", content.average.english())
        assertEquals("Average · −2 % vs usual", content.comparison.english())
        assertEquals(96f..98f, content.trend.chart?.points?.last()?.band)
    }

    @Test
    fun theUsualRangeNeverPassesAHundredPercent() {
        val chart =
            assertNotNull(content((0..20).map { Spo2PreviewData.night(it, average = 100.0) }.reversed()).trend.chart)

        assertEquals(99f..100f, chart.points.last().band)
        assertEquals(100f, chart.axis.max)

        val firstNight = content(listOf(Spo2PreviewData.night(0, average = 100.0))).trend.chart
        assertEquals(listOf(99, 100), firstNight?.axis?.gridlines, "also before there is a usual range")
    }

    @Test
    fun theCurveKeepsItsGapsAndTimes() {
        val night = Spo2PreviewData.night(0)
        val start = night.startUnixS!!
        val length = night.endUnixS!! - start
        val samples = listOf(0L, 300L, length - 300, length).map { TimedValue(start + it, 96.0) }
        val curve = assertNotNull(content(listOf(night.copy(spo2Curve = samples))).curve)

        assertEquals(listOf(2, 2), curve.stretches.map { it.size })
        assertEquals(0f, curve.stretches.first().first().at)
        assertEquals(1f, curve.stretches.last().last().at)
        assertEquals(listOf(90, 95, 100), curve.axis.gridlines, "a quiet night looks quiet")
        assertEquals("Blood oxygen from 23:16 to 06:52: between 96 % and 96 %", curve.description.english())
        assertEquals(listOf("00:00", "02:00", "04:00", "06:00"), curve.ticks.map { it.label })
    }

    /** The summary only knows that there were no values lately. The ring's own answer beats that. */
    @Test
    fun theRingsOwnSettingExplainsAMissingCurve() = runTest(dispatcher) {
        val nights = Spo2PreviewData.nights().dropLast(1) + Spo2PreviewData.night(0, average = null)
        val repo = FakeSummaryRepository(ready(nights, measurementOn = false))
        val vm = observed(repo)
        advanceUntilIdle()
        assertEquals(NOT_MEASURED_LATELY, vm.content().curveNote)

        fun noteWhen(spo2On: Boolean): UiText? {
            settings.value = RingSettings(measurements = Measurements(heartRateOn = false, spo2On = spo2On))
            advanceUntilIdle()
            return vm.content().curveNote
        }
        assertEquals(SWITCHED_OFF, noteWhen(spo2On = false))
        assertEquals(NO_VALUES_LATELY, noteWhen(spo2On = true))
    }

    @Test
    fun whatTheRingSaysNeverExplainsDemoNightsOrHidesACurve() {
        val nights = Spo2PreviewData.nights().dropLast(1) + Spo2PreviewData.night(0, average = null)
        val demo = SummaryState.Ready(Summary(nights, null, true), fromDemo = true)
        val state = demo.toSpo2UiState(Spo2PreviewData.today, TimeZone.UTC, ringMeasures = false)
        assertEquals("No blood oxygen curve for this night", assertIs<Spo2UiState.Content>(state).curveNote?.english())

        val measured = ready(Spo2PreviewData.nights())
            .toSpo2UiState(Spo2PreviewData.today, TimeZone.UTC, ringMeasures = false)
        assertNotNull(assertIs<Spo2UiState.Content>(measured).curve)
        assertNull(measured.curveNote)
    }

    @Test
    fun aNightWithoutValuesSaysWhy() {
        val nights = Spo2PreviewData.nights().dropLast(1) + Spo2PreviewData.night(0, average = null)

        val off = content(nights, measurementOn = false)
        assertEquals("—", off.average.english())
        assertEquals("Not measured", off.comparison.english())
        assertEquals(NOT_MEASURED_LATELY, off.curveNote)
        assertNull(off.curve)
        assertNotNull(off.trend.chart, "older nights stay visible")

        for (on in listOf(true, null)) {
            val missing = content(nights, on)
            assertEquals("Not measured", missing.comparison.english())
            assertEquals("No blood oxygen curve for this night", missing.curveNote?.english())
        }
    }
}
