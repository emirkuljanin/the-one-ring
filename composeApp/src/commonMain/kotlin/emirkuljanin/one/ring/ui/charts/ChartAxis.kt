package emirkuljanin.one.ring.ui.charts

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.floor

/**
 * A value axis with round gridlines, starting near the lowest value. Bar charts must include 0 in the values.
 * [label] writes a gridline's value.
 */
data class ValueAxis(
    val gridlines: List<Int>,
    val label: (Int) -> String = ::groupedDigits,
) {
    val min: Float get() = gridlines.first().toFloat()
    val max: Float get() = gridlines.last().toFloat()

    companion object {
        private val steps = listOf(1, 2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000, 5000, 10_000, 20_000)
        private const val MAX_STEPS = 4

        /**
         * Round gridlines around [values], at most five of them. When every value is at [limit], the highest that
         * can exist, the axis opens downwards.
         */
        fun around(values: List<Float>, limit: Float = Float.MAX_VALUE): ValueAxis {
            val low = values.minOrNull() ?: 0f
            val high = values.maxOrNull() ?: 1f
            val step = steps.firstOrNull { ceil(high / it) - floor(low / it) <= MAX_STEPS } ?: steps.last()
            val first = floor(low / step).toInt() - if (low >= limit) 1 else 0
            val last = ceil(high / step).toInt().coerceAtLeast(first + 1)
            return ValueAxis((first..last).map { it * step })
        }
    }
}

private const val HALF = 0.5f

/** How much of its slot a bar fills. */
private const val BAR_SHARE = 0.65f

/** Taller with larger text, so that the plot keeps its size. */
@Composable
internal fun chartHeight(): Dp = 170.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)

@Composable
internal fun chartTextStyle(): TextStyle =
    MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)

/** More than the labels of one chart, so that drawing again measures nothing. The default is 8. */
internal const val LABEL_CACHE = 40

/** Label every n-th day, so that large text doesn't overlap. */
internal fun labelStep(labelWidth: Float, slotWidth: Float): Int =
    if (slotWidth <= 0f) 1 else ceil(labelWidth / slotWidth).toInt().coerceAtLeast(1)

/** The small text around a chart. [axisLabel] writes the values of the gridlines. */
internal class ChartLabels(
    private val measurer: TextMeasurer,
    private val style: TextStyle,
    private val axisLabel: (Int) -> String = ::groupedDigits,
) {
    fun measure(text: String): TextLayoutResult = measurer.measure(text, style)

    fun measure(gridline: Int): TextLayoutResult = measure(axisLabel(gridline))
}

/** Where the days or hours of a chart go: right of the axis labels and above the slot labels. */
internal class PlotArea(
    val left: Float,
    private val top: Float,
    private val bottom: Float,
    val slot: Float,
    private val min: Float,
    private val max: Float,
) {
    /** The middle of a slot. */
    fun x(index: Int): Float = left + (index + HALF) * slot

    fun y(value: Float): Float = bottom - (value - min) / (max - min) * (bottom - top)
}

/** `null` when there is no room to draw. */
internal fun DrawScope.plotArea(
    labels: ChartLabels,
    gridlines: List<Int>,
    slots: Int,
    min: Float,
    max: Float,
): PlotArea? {
    val left = gutter(labels, gridlines)
    val labelHeight = labels.measure("0").size.height
    val slot = (size.width - left) / slots
    val bottom = size.height - labelHeight - 6.dp.toPx()
    return if (slot > 0f) PlotArea(left, labelHeight / 2f, bottom, slot, min, max) else null
}

/** Width of the axis labels left of the plot. */
internal fun Density.gutter(labels: ChartLabels, gridlines: List<Int>): Float =
    (gridlines.maxOfOrNull { labels.measure(it).size.width } ?: 0) + 8.dp.toPx()

/** As wide as the slot allows with some room between the bars. */
internal fun Density.barWidth(slot: Float): Float = (slot * BAR_SHARE).coerceAtMost(24.dp.toPx())

/** Horizontal lines with their values in the gutter. */
internal fun DrawScope.drawGrid(gridlines: List<Int>, labels: ChartLabels, color: Color, plot: PlotArea) =
    gridlines.forEach { value ->
        val label = labels.measure(value)
        val at = plot.y(value.toFloat())
        drawText(label, topLeft = Offset(0f, at - label.size.height / 2))
        drawLine(color, Offset(plot.left, at), Offset(size.width, at), 1.dp.toPx())
    }

/** A label below the plot, centred on [centre] but never cut off at the right edge. */
internal fun DrawScope.drawXLabel(label: TextLayoutResult, centre: Float) {
    val x = (centre - label.size.width / 2).coerceAtMost(size.width - label.size.width)
    drawText(label, topLeft = Offset(x, size.height - label.size.height))
}

/** A label under a time axis, at a fraction (0–1) of the plot's width. */
data class AxisTick(
    val label: String,
    val at: Float,
)

/**
 * Which labels to draw, as indices into [at] (positions as fractions of [plotWidth]): those that aren't cut off at
 * an edge, or every n-th of them when they don't all fit with a [gap] in between.
 */
internal fun visibleTicks(at: List<Float>, labelWidths: List<Int>, plotWidth: Float, gap: Float): List<Int> {
    val whole = at.indices.filter { index ->
        val centre = at[index] * plotWidth
        val half = labelWidths[index] * HALF
        centre - half >= 0f && centre + half <= plotWidth
    }
    val widest = whole.maxOfOrNull { labelWidths[it] } ?: return emptyList()
    val spacing = at.zipWithNext { a, b -> (b - a) * plotWidth }.minOrNull() ?: plotWidth
    val step = labelStep(widest + gap, spacing)
    return whole.filterIndexed { index, _ -> index % step == 0 }
}

/** The labels under a time axis, evenly thinned out when they don't all fit. */
internal fun DrawScope.drawTimeTicks(ticks: List<AxisTick>, labels: ChartLabels, left: Float) {
    val width = size.width - left
    val texts = ticks.map { labels.measure(it.label) }
    visibleTicks(ticks.map { it.at }, texts.map { it.size.width }, width, 8.dp.toPx()).forEach { index ->
        val text = texts[index]
        val x = left + ticks[index].at * width - text.size.width / 2
        drawText(text, topLeft = Offset(x, size.height - text.size.height))
    }
}
