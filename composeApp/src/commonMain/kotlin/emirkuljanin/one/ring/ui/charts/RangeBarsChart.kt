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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.theme.SeriesColor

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
    val description: String,
)

/** Floating bars: each shows the range of its slot, not an amount. */
@Composable
fun RangeBarsChart(model: RangeBarsModel, modifier: Modifier = Modifier) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val markColor = MaterialTheme.colorScheme.surface
    val textStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val labels = ChartLabels(rememberTextMeasurer(cacheSize = LABEL_CACHE), textStyle)
    val textScale = LocalDensity.current.fontScale.coerceAtLeast(1f)

    Canvas(
        modifier.fillMaxWidth().height(170.dp * textScale).semantics { contentDescription = model.description },
    ) {
        val left = gutter(labels, model.axis.gridlines, gap = 8.dp.toPx())
        val labelHeight = labels.measure("0").size.height
        val top = labelHeight / 2f
        val bottom = size.height - labelHeight - 6.dp.toPx()
        val slot = (size.width - left) / model.bars.size
        if (slot <= 0f) return@Canvas
        val barWidth = (slot * 0.65f).coerceAtMost(24.dp.toPx())
        fun y(value: Float) = bottom - (value - model.axis.min) / (model.axis.max - model.axis.min) * (bottom - top)

        drawGrid(model.axis.gridlines, labels, gridColor, left, ::y)
        model.bars.forEachIndexed { i, bar ->
            if (bar == null) return@forEachIndexed
            val x = left + (i + 0.5f) * slot - barWidth / 2
            // At least as high as it is wide, so an hour with one steady value stays visible.
            val height = (y(bar.low) - y(bar.high)).coerceAtLeast(barWidth)
            val upper = (y(bar.high) + y(bar.low) - height) / 2
            drawRoundRect(SeriesColor, Offset(x, upper), Size(barWidth, height), CornerRadius(barWidth / 2))
            drawLine(markColor, Offset(x, y(bar.middle)), Offset(x + barWidth, y(bar.middle)), 2.dp.toPx())
        }
        model.labels.forEach { (i, text) -> drawXLabel(labels.measure(text), left + (i + 0.5f) * slot) }
    }
}
