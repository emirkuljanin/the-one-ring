package emirkuljanin.one.ring.ui.charts

import kotlin.test.Test
import kotlin.test.assertEquals

class ChartAxisTest {
    @Test
    fun gridlinesAreRoundAndAroundTheValues() {
        assertEquals(listOf(45, 50, 55, 60), ValueAxis.around(listOf(48.5f, 57f)).gridlines)
        assertEquals(listOf(40, 60, 80, 100, 120), ValueAxis.around(listOf(46f, 118f)).gridlines)
        assertEquals(listOf(50, 51), ValueAxis.around(listOf(50f)).gridlines, "one value still has a height")
        assertEquals(listOf(99, 100), ValueAxis.around(listOf(100f), limit = 100f).gridlines, "nothing above the limit")
        assertEquals(listOf(-5, 0, 5), ValueAxis.around(listOf(-5f, 5f)).gridlines, "through 0")
        assertEquals(listOf(-10, -5, 0, 5), ValueAxis.around(listOf(-6f, 5f)).gridlines)
    }

    @Test
    fun timeLabelsAreEvenAndNeverCutOff() {
        fun visible(at: List<Float>, width: Int) = visibleTicks(at, at.map { width }, plotWidth = 100f, gap = 5f)
        val quarters = listOf(0.1f, 0.3f, 0.5f, 0.7f, 0.9f)

        assertEquals(listOf(0, 1, 2, 3, 4), visible(quarters, width = 14), "all fit")
        assertEquals(listOf(0, 2, 4), visible(quarters, width = 18), "every second one, evenly")
        assertEquals(listOf(1, 3), visible(quarters, width = 24), "the outer ones would be cut off")
        assertEquals(listOf(1), visible(listOf(0.02f, 0.5f), width = 10), "cut off on the left")
        assertEquals(listOf(0), visible(listOf(0.5f, 0.98f), width = 10), "cut off on the right")
        assertEquals(listOf(0), visible(listOf(0.5f), width = 90), "a single one")
        assertEquals(emptyList(), visible(emptyList(), width = 10))
    }

    @Test
    fun thePickedDayAlwaysHasItsLabel() {
        assertEquals(listOf(0, 3, 6, 9), labelledDays(count = 10, every = 3, selected = null))
        assertEquals(listOf(0, 3, 6, 9), labelledDays(count = 10, every = 3, selected = 6))
        assertEquals(listOf(0, 5, 9), labelledDays(count = 10, every = 3, selected = 5), "3 and 6 would touch it")
        assertEquals(listOf(0, 3, 8), labelledDays(count = 10, every = 3, selected = 8), "even before the newest")
    }

    @Test
    fun runsEndAtGaps() {
        val points = listOf(1f, 2f, null, 3f, null, null, 4f, 5f).map { BandPoint("", it, null) }
        val runs = runsOf(points) { it.value }.map { run -> run.map { it.first } }
        assertEquals(listOf(listOf(0, 1), listOf(3), listOf(6, 7)), runs)
    }
}
