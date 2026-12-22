package emirkuljanin.one.ring.core.domain

import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.trends.Baseline
import emirkuljanin.one.ring.core.domain.trends.NightMetric
import emirkuljanin.one.ring.core.domain.trends.nightlyTrend
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class BaselineTest {
    private val today = LocalDate(2026, 12, 18)

    private fun night(daysAgo: Int, rhr: Double?) = Night(
        wakeDate = today.minus(DatePeriod(days = daysAgo)),
        startUnixS = null,
        endUnixS = null,
        inBedHours = 8.0,
        asleepMin = null,
        efficiencyPct = null,
        restingHrBpm = rhr,
        hrvRmssdMs = null,
        spo2Percent = null,
    )

    private fun lastPoint(vararg nights: Night) =
        nightlyTrend(nights.toList(), NightMetric.RestingHr, today, nights = 30).last()

    @Test
    fun theBandIsTheMedianAndSpreadOfEarlierNights() {
        // Earlier values 50, 52, 54, 56, 58: median 54, absolute deviations 4 2 0 2 4, so MAD 2.
        val point = lastPoint(*(1..5).map { night(it, 48.0 + 2 * it) }.toTypedArray(), night(0, 90.0))

        assertEquals(Baseline(54.0, 1.4826 * 2), point.baseline)
        assertEquals(36.0, point.vsUsual)
    }

    @Test
    fun equalNightsStillHaveABand() {
        val point = lastPoint(*(1..6).map { night(it, 50.0) }.toTypedArray(), night(0, 50.0))
        assertEquals(Baseline(50.0, 1.0), point.baseline)
    }

    @Test
    fun fourEarlierNightsAreTooFew() {
        val point = lastPoint(*(1..4).map { night(it, 50.0) }.toTypedArray(), night(0, 51.0))
        assertNull(point.baseline)
        assertNull(point.vsUsual)
        assertEquals(51.0, point.value)
    }

    @Test
    fun onlyTheLastFourteenValidNightsCount() {
        val recent = (1..14).map { night(it, 50.0) }
        val older = (15..40).map { night(it, 80.0) }
        assertEquals(50.0, lastPoint(*(recent + older).toTypedArray()).baseline?.median)

        // Two of them weren't measured, so two older nights fill in.
        val withHoles = recent.map { if (it.wakeDate.day % 7 == 3) it.copy(restingHrBpm = null) else it }
        assertEquals(50.0, lastPoint(*(withHoles + older).toTypedArray()).baseline?.median)
    }

    @Test
    fun aLongBreakFallsBackToSixtyNights() {
        // The last 14 valid nights alone would give 60.
        val beforeTheBreak = (20..29).map { night(it, 60.0) } + (30..50).map { night(it, 80.0) }
        val sinceThen = (1..4).map { night(it, 50.0) }
        assertEquals(80.0, lastPoint(*(beforeTheBreak + sinceThen).toTypedArray()).baseline?.median)

        val tooOld = (61..80).map { night(it, 60.0) }
        assertNull(lastPoint(*(tooOld + sinceThen).toTypedArray()).baseline)
    }

    @Test
    fun missingNightsAreGapsWithABaseline() {
        val trend = nightlyTrend((1..10).filter { it != 3 }.map { night(it, 50.0) }, NightMetric.RestingHr, today, 30)

        assertEquals(30, trend.size)
        val gap = trend.single { it.wakeDate == today.minus(DatePeriod(days = 3)) }
        assertNull(gap.value)
        assertNotNull(gap.baseline)
    }
}
