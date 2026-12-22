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
    }

    @Test
    fun runsEndAtGaps() {
        val points = listOf(1f, 2f, null, 3f, null, null, 4f, 5f).map { BandPoint("", it, null) }
        val runs = runsOf(points) { it.value }.map { run -> run.map { it.first } }
        assertEquals(listOf(listOf(0, 1), listOf(3), listOf(6, 7)), runs)
    }
}
