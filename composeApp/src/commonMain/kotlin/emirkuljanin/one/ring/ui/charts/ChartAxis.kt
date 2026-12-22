package emirkuljanin.one.ring.ui.charts

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor

/** A value axis that doesn't start at zero: for charts where position matters, not bar length. */
data class ValueAxis(val gridlines: List<Int>) {
    val min: Float get() = gridlines.first().toFloat()
    val max: Float get() = gridlines.last().toFloat()

    companion object {
        private val steps = listOf(1, 2, 5, 10, 20, 50, 100)
        private const val MAX_STEPS = 4

        /** Round gridlines around [values], at most five of them. */
        fun around(values: List<Float>): ValueAxis {
            val low = values.minOrNull() ?: 0f
            val high = values.maxOrNull() ?: 1f
            val step = steps.firstOrNull { ceil(high / it) - floor(low / it) <= MAX_STEPS } ?: steps.last()
            val first = floor(low / step).toInt()
            val last = ceil(high / step).toInt().coerceAtLeast(first + 1)
            return ValueAxis((first..last).map { it * step })
        }
    }
}

/** More than the labels of one chart, so that drawing again measures nothing. The default is 8. */
internal const val LABEL_CACHE = 40

/** Label every n-th day, so that large text doesn't overlap. */
internal fun labelStep(labelWidth: Float, slotWidth: Float): Int =
    if (slotWidth <= 0f) 1 else ceil(labelWidth / slotWidth).toInt().coerceAtLeast(1)

/** The small text around a chart. */
internal class ChartLabels(
    private val measurer: TextMeasurer,
    private val style: TextStyle,
) {
    fun measure(text: String): TextLayoutResult = measurer.measure(text, style)
}

/** Width of the axis labels left of the plot. */
internal fun gutter(labels: ChartLabels, gridlines: List<Int>, gap: Float): Float =
    (gridlines.maxOfOrNull { labels.measure("$it").size.width } ?: 0) + gap

/** Horizontal lines with their values in the gutter. */
internal fun DrawScope.drawGrid(
    gridlines: List<Int>,
    labels: ChartLabels,
    color: Color,
    left: Float,
    y: (Float) -> Float,
) = gridlines.forEach { value ->
    val label = labels.measure("$value")
    val at = y(value.toFloat())
    drawText(label, topLeft = Offset(0f, at - label.size.height / 2))
    drawLine(color, Offset(left, at), Offset(size.width, at), 1.dp.toPx())
}

/** A label below the plot, centred on [centre] but never cut off at the right edge. */
internal fun DrawScope.drawXLabel(label: TextLayoutResult, centre: Float) {
    val x = (centre - label.size.width / 2).coerceAtMost(size.width - label.size.width)
    drawText(label, topLeft = Offset(x, size.height - label.size.height))
}
