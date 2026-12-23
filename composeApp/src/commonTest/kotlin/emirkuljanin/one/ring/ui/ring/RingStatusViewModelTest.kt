package emirkuljanin.one.ring.ui.ring

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.domain.model.Battery
import emirkuljanin.one.ring.core.domain.model.RingInfo
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.model.TimedValue
import emirkuljanin.one.ring.core.testing.FakeSummaryRepository
import emirkuljanin.one.ring.ui.components.DASH
import emirkuljanin.one.ring.ui.text.english
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class RingStatusViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private var now = Instant.parse("2026-12-18T09:00:00Z")
    private val clock = object : Clock {
        override fun now(): Instant = now
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun ready(battery: Battery?, ring: RingInfo? = null) =
        SummaryState.Ready(Summary(emptyList(), null, null, ring = ring, battery = battery), fromDemo = false)

    private fun content(battery: Battery?, ring: RingInfo? = null, timeZone: TimeZone = TimeZone.UTC) =
        assertIs<RingStatusUiState.Content>(ready(battery, ring).toRingStatusUiState(now, timeZone))

    /** One reading per entry, this long before [now]. */
    private fun history(ages: List<Duration>) = ages.map { TimedValue((now - it).epochSeconds, 60.0) }

    @Test
    fun theLevelShowsWithItsTimeAndTheRing() {
        val content = content(Battery(63, now - 3.hours, emptyList()), RingInfo("…1234", "2.9.1", 48_200))

        assertEquals(
            listOf("63 %", "06:00 · 3 h ago", "…1234", "2.9.1", "48,200"),
            with(content) { listOf(battery?.level, battery?.recorded, serial, firmware, storedEvents) }
                .map { it?.english() },
        )
        assertEquals(false, content.battery?.isStale)
        assertNull(content.battery?.history)
    }

    @Test
    fun whatIsNotKnownIsADash() {
        assertEquals(RingStatusUiState.Content(null, DASH, DASH, DASH), content(battery = null))
    }

    @Test
    fun aReadingIsStaleAfterTwelveHoursOrWithoutATime() {
        fun isStale(recordedAt: Instant?) = content(Battery(63, recordedAt, emptyList())).battery?.isStale

        assertEquals(false, isStale(now - 12.hours))
        assertEquals(true, isStale(now - 12.hours - 1.minutes))
        assertEquals(true, isStale(null))
        assertEquals("Time unknown", content(Battery(63, null, emptyList())).battery?.recorded?.english())
    }

    @Test
    fun aReadingFromTheFutureHasNoKnownTime() {
        fun battery(ahead: Duration) = assertNotNull(content(Battery(63, now + ahead, emptyList())).battery)

        assertEquals("09:05 · just now" to false, battery(5.minutes).let { it.recorded.english() to it.isStale })
        assertEquals("Time unknown" to true, battery(6.minutes).let { it.recorded.english() to it.isStale })
        assertEquals("Time unknown" to true, battery(60.days).let { it.recorded.english() to it.isStale })
    }

    @Test
    fun theLineBreaksWhereTheRingWasSilentForMoreThanTwoHours() {
        val ages = listOf(10.hours, 8.hours, 5.hours + 59.minutes, 3.hours)
        val curve = assertNotNull(content(Battery(60, now, history(ages))).battery?.history)

        assertEquals(listOf(2, 1, 1), curve.stretches.map { it.size })
        assertEquals(0f, curve.stretches.first().first().at)
        assertEquals(1f, curve.stretches.last().last().at)
        assertEquals(0f to 100f, curve.axis.min to curve.axis.max)
        assertEquals("Battery from Thu 17 Dec to Fri 18 Dec: between 60 % and 60 %", curve.description.english())
    }

    @Test
    fun aHistoryTooShortForTimeLabelsIsNotDrawn() {
        fun curve(vararg minutesAgo: Int) =
            content(Battery(60, now, history(minutesAgo.map { it.minutes }))).battery?.history

        assertNull(curve())
        assertNull(curve(60))
        assertNull(curve(239, 120, 0))
        assertEquals(listOf("06:00", "08:00"), curve(240, 120, 0)?.ticks?.map { it.label })
    }

    @Test
    fun aFewHoursShowHoursAndLongerShowsDays() {
        fun ticks(span: Duration, timeZone: TimeZone = TimeZone.UTC) = content(
            Battery(60, now, history(listOf(span, Duration.ZERO))),
            timeZone = timeZone,
        ).battery?.history?.ticks.orEmpty()

        assertEquals(listOf("04:00", "06:00", "08:00"), ticks(6.hours).map { it.label })
        assertEquals(listOf("16", "17", "18"), ticks(3.days).map { it.label })
        assertEquals(listOf("5", "18"), ticks(14.days).map { it.label }.let { listOf(it.first(), it.last()) })
        assertEquals(15f / 72, ticks(3.days).first().at, 0.001f, "midnight is 15 h after 09:00")
        // Midnight in Sarajevo is 23:00 UTC.
        assertEquals(14f / 72, ticks(3.days, TimeZone.of("Europe/Sarajevo")).first().at, 0.001f)
    }

    @Test
    fun theReasonForNoDataAndErrorsShow() {
        fun SummaryState.ui() = toRingStatusUiState(now, TimeZone.UTC)

        assertEquals(RingStatusUiState.Loading, SummaryState.Loading.ui())
        assertEquals(
            "No ring yet: pair yours below",
            assertIs<RingStatusUiState.Empty>(SummaryState.NoData(NoDataReason.NotPaired).ui()).message.english(),
        )
        val notSynced = assertIs<RingStatusUiState.Empty>(SummaryState.NoData(NoDataReason.NotSynced).ui())
        assertTrue("first sync" in notSynced.message.english())
        assertEquals(
            "Your data couldn't be read. Details: broken",
            assertIs<RingStatusUiState.Error>(SummaryState.Failed(RingError.Failed("broken")).ui()).message.english(),
        )
    }

    @Test
    fun theAgeMovesOnAndTheBadgeAppears() = runTest(dispatcher) {
        val ticks = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
        val repository = FakeSummaryRepository(ready(Battery(63, now - 11.hours, emptyList())))
        val vm = RingStatusViewModel(repository, clock, TimeZone.UTC, ticks)
        backgroundScope.launch { vm.state.collect {} }
        advanceUntilIdle()
        assertFalse(assertIs<RingStatusUiState.Content>(vm.state.value).battery!!.isStale)

        now += 2.hours
        ticks.emit(Unit)
        advanceUntilIdle()

        val battery = assertNotNull(assertIs<RingStatusUiState.Content>(vm.state.value).battery)
        assertEquals("22:00 · 13 h ago", battery.recorded?.english())
        assertTrue(battery.isStale)
    }

    @Test
    fun retryLoadsAgain() = runTest(dispatcher) {
        val repository = FakeSummaryRepository(
            initial = SummaryState.Failed(RingError.Failed("broken")),
            nextRefresh = ready(Battery(63, now, emptyList())),
        )
        val vm =
            RingStatusViewModel(
                repository,
                clock,
                TimeZone.UTC,
                MutableSharedFlow<Unit>(replay = 1).apply {
                    tryEmit(Unit)
                },
            )
        backgroundScope.launch { vm.state.collect {} }

        vm.retry()
        advanceUntilIdle()

        assertEquals(1, repository.refreshCalls)
        assertIs<RingStatusUiState.Content>(vm.state.value)
    }
}
