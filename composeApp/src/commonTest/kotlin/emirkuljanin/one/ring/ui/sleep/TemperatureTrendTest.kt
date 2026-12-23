package emirkuljanin.one.ring.ui.sleep

import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.ui.components.UsualComparison
import emirkuljanin.one.ring.ui.components.english
import emirkuljanin.one.ring.ui.components.signedTenths
import emirkuljanin.one.ring.ui.components.toTenths
import emirkuljanin.one.ring.ui.text.english
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.minus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TemperatureTrendTest {
    private val today = SleepPreviewData.today

    /** One night per value, the last one ending today. */
    private fun nights(vararg temperatures: Double?): List<Night> = temperatures.mapIndexed { i, temperature ->
        SleepPreviewData.nights().last().copy(
            wakeDate = today.minus(DatePeriod(days = temperatures.lastIndex - i)),
            skinTemperatureC = temperature,
        )
    }

    private fun trend(nights: List<Night>, dropped: Int = 0) = temperatureTrend(nights, nights.dropLast(dropped), today)

    /** Ten nights at 34.0 °C, then [last]. */
    private fun after(last: Double?) = trend(nights(*Array(10) { 34.0 }, last))

    @Test
    fun theHeadlineIsOnlyTheDifference() {
        assertEquals("Last night", after(34.3).night.english())
        assertEquals("+0.3 °C" to "vs usual", after(34.3).trend.latest.english())
        assertEquals("−0.4 °C" to "vs usual", after(33.6).trend.latest.english())
        assertEquals("0.0 °C" to "Same as usual", after(34.0).trend.latest.english())
        assertEquals("0.0 °C" to "Same as usual", after(33.96).trend.latest.english(), "no \"−0.0\"")
        assertEquals("—" to "Not measured", after(null).trend.latest.english())
    }

    @Test
    fun theChartIsAroundZeroWithSignedLabels() {
        val chart = assertNotNull(after(34.3).trend.chart)

        assertEquals(30, chart.points.size)
        assertEquals("18", chart.points.last().label)
        assertEquals(29, chart.selected)
        // In tenths. The first five nights have too few before them.
        assertEquals(listOf(0f, 0f, 0f, 0f, 0f, 3f), chart.points.mapNotNull { it.value })
        assertEquals(-1f..1f, chart.points.last().band, "the smallest range is 0.1 °C both ways")
        assertEquals(listOf("−0.5", "0.0", "+0.5"), chart.axis.gridlines.map { chart.axis.label(it).english() })
        assertEquals(
            "Skin temperature in the last 30 nights: 6 compared with your usual, from 0.0 to +0.3 °C",
            chart.description.english(),
        )
    }

    @Test
    fun aWarmNightRaisesTheAxis() {
        val axis = assertNotNull(after(35.4).trend.chart).axis
        assertEquals(listOf("−0.5", "0.0", "+0.5", "+1.0", "+1.5"), axis.gridlines.map { axis.label(it).english() })
    }

    @Test
    fun aNightWithoutAValueIsAGapInsideTheRange() {
        val last = assertNotNull(after(null).trend.chart).points.last()
        assertNull(last.value)
        assertEquals(-1f..1f, last.band)
    }

    @Test
    fun theFirstNightsSayWhatIsMissing() {
        val first = trend(nights(34.0, 34.1, 34.0)).trend
        assertEquals("—" to "Not enough nights yet (2/5)", first.latest.english())
        assertNull(first.chart)
        assertFalse(first.hasBand)
        assertEquals("The chart starts with your 6th measured night", first.note?.english())
        val sixthMissing = trend(nights(34.0, 34.1, 34.0, 34.2, 34.1, null)).trend
        assertEquals("The chart starts with your 6th measured night", sixthMissing.note?.english())

        assertEquals("No values in the last 30 nights", trend(nights(null, null)).trend.note?.english())
    }

    @Test
    fun aNightJustInsideTheUsualRangeIsDrawnInside() {
        // Median 34.25 and half-width 0.37: at −0.35 it's inside, but rounded to −0.4 it would be outside.
        val history = arrayOf<Double?>(
            34.0, 34.6, 34.2, 34.0, 34.4, 34.3, 34.3, 34.6, 34.6, 34.5, 33.8, 34.1, 34.1, 33.6,
        )
        val trend = trend(nights(*history, 33.9)).trend
        val last = assertNotNull(trend.chart).points.last()
        assertEquals(-3.5f, assertNotNull(last.value), absoluteTolerance = 0.001f)
        assertTrue(last.value!! in last.band!!)
        assertEquals("−0.4 °C", trend.latest.value.english(), "only the text is rounded")
    }

    @Test
    fun aPickedNightOutsideTheChartIsNotMarked() {
        val nights = nights(*Array(40) { 34.0 })
        assertNull(assertNotNull(trend(nights, dropped = 35).trend.chart).selected)
    }

    @Test
    fun anOlderNightIsComparedWithTheOnesBeforeIt() {
        val nights = nights(34.0, 34.0, 34.0, 34.0, 34.0, 34.2, 35.0)
        val picked = trend(nights, dropped = 1)
        assertEquals("Night to Thu 17 Dec", picked.night.english())
        assertEquals("+0.2 °C" to "vs usual", picked.trend.latest.english())
        assertEquals(trend(nights).trend.chart?.points, picked.trend.chart?.points, "the chart doesn't move")
        assertEquals(28, picked.trend.chart?.selected)

        val early = trend(nights, dropped = 4).trend.latest
        assertEquals("—" to "Not enough nights before it (2/5)", early.english())
    }

    @Test
    fun tenthsRoundTheSizeAndKeepTheSign() {
        assertEquals(listOf(2, -2, 0, 0), listOf(34.15 - 34.0, 34.0 - 34.15, 0.04, -0.04).map { it.toTenths() })
        assertEquals(listOf("+1.2", "0.0", "−0.3"), listOf(12, 0, -3).map { signedTenths(it).english() })
    }
}
