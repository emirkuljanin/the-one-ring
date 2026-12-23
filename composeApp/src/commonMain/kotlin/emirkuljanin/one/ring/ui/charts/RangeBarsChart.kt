package emirkuljanin.one.ring.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.asString
import emirkuljanin.one.ring.ui.theme.LocalChartColors

/** From [low] to [high], with a mark at [middle]. */
data class RangeBar(
    val low: Float,
    val high: Float,
    val middle: Float,
)

data class RangeBarsModel(
    /** One per slot. `null` is a gap. */
    val bars: List<RangeBar?>,
    /** Slot index to label. */
    val labels: Map<Int, String>,
    val axis: ValueAxis,
    /** One sentence for screen readers. */
    val description: UiText,
)

/** Floating bars: each shows the range of its slot, not an amount. */
@Composable
fun RangeBarsChart(model: RangeBarsModel, modifier: Modifier = Modifier) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val seriesColor = LocalChartColors.current.series
    val markColor = MaterialTheme.colorScheme.surface
    val gridlines = gridlineTexts(model.axis.gridlines, model.axis.label)
    val labels = ChartLabels(rememberTextMeasurer(cacheSize = LABEL_CACHE), chartTextStyle(), gridlines)
    val description = model.description.asString()

    Canvas(
        modifier.fillMaxWidth().height(chartHeight()).semantics { contentDescription = description },
    ) {
        val axis = model.axis
        val plot = plotArea(labels, axis.gridlines, model.bars.size, axis.min, axis.max) ?: return@Canvas
        val barWidth = barWidth(plot.slot)

        drawGrid(axis.gridlines, labels, gridColor, plot)
        model.bars.forEachIndexed { i, bar ->
            if (bar == null) return@forEachIndexed
            val x = plot.x(i) - barWidth / 2
            // At least as high as it is wide, so an hour with one steady value stays visible.
            val height = (plot.y(bar.low) - plot.y(bar.high)).coerceAtLeast(barWidth)
            val upper = (plot.y(bar.high) + plot.y(bar.low) - height) / 2
            drawRoundRect(seriesColor, Offset(x, upper), Size(barWidth, height), CornerRadius(barWidth / 2))
            drawLine(markColor, Offset(x, plot.y(bar.middle)), Offset(x + barWidth, plot.y(bar.middle)), 2.dp.toPx())
        }
        model.labels.forEach { (i, text) -> drawXLabel(labels.measure(text), plot.x(i)) }
    }
}
