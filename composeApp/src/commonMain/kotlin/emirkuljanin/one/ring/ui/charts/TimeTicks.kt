package emirkuljanin.one.ring.ui.charts

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp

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
        val half = labelWidths[index] / 2f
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
