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
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.core.domain.model.SleepStage
import emirkuljanin.one.ring.ui.theme.LocalStageColors

/** A stretch in one stage. [from] and [to] are fractions (0–1) of the chart's width. */
data class HypnogramSegment(
    val stage: SleepStage,
    val from: Float,
    val to: Float,
)

/** A label under the time axis, at a fraction (0–1) of the chart's width. */
data class AxisTick(
    val label: String,
    val at: Float,
)

data class HypnogramModel(
    val segments: List<HypnogramSegment>,
    val ticks: List<AxisTick>,
    /** One sentence for screen readers. */
    val description: String,
)

/** Top to bottom, as in docs/product.md. */
private val rows = listOf(SleepStage.Awake, SleepStage.Rem, SleepStage.Light, SleepStage.Deep)

/** Sleep stages over time: one row per stage, and a thin line where one stage follows another. */
@Composable
fun HypnogramChart(model: HypnogramModel, modifier: Modifier = Modifier) {
    val stageColors = LocalStageColors.current
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val textStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer(cacheSize = LABEL_CACHE)
    val textScale = LocalDensity.current.fontScale.coerceAtLeast(1f)

    Canvas(
        modifier.fillMaxWidth().height(150.dp * textScale).semantics { contentDescription = model.description },
    ) {
        val names = rows.map { measurer.measure(it.label, textStyle) }
        val left = names.maxOf { it.size.width } + 8.dp.toPx()
        val axisHeight = names.first().size.height + 6.dp.toPx()
        val rowHeight = (size.height - axisHeight) / rows.size
        val plotWidth = size.width - left
        val barHeight = rowHeight * 0.6f
        fun x(fraction: Float) = left + fraction * plotWidth
        fun centre(stage: SleepStage) = (rows.indexOf(stage) + 0.5f) * rowHeight

        rows.forEachIndexed { i, stage ->
            val y = centre(stage)
            drawText(names[i], topLeft = Offset(0f, y - names[i].size.height / 2))
            drawLine(lineColor, Offset(left, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
        }
        model.segments.zipWithNext { a, b ->
            // Only where they touch: an unknown stretch between them stays a gap.
            if (a.to == b.from) {
                drawLine(
                    lineColor,
                    Offset(x(b.from), centre(a.stage)),
                    Offset(x(b.from), centre(b.stage)),
                    strokeWidth = 1.dp.toPx(),
                )
            }
        }
        model.segments.forEach { segment ->
            val width = (x(segment.to) - x(segment.from)).coerceAtLeast(1.dp.toPx())
            drawRoundRect(
                stageColors[segment.stage],
                topLeft = Offset(x(segment.from), centre(segment.stage) - barHeight / 2),
                size = Size(width, barHeight),
                cornerRadius = CornerRadius(minOf(2.dp.toPx(), width / 2)),
            )
        }
        var freeFrom = left
        model.ticks.forEach { tick ->
            val label = measurer.measure(tick.label, textStyle)
            val start = x(tick.at) - label.size.width / 2
            if (start >= freeFrom && start + label.size.width <= size.width) {
                drawText(label, topLeft = Offset(start, size.height - label.size.height))
                freeFrom = start + label.size.width + 8.dp.toPx()
            }
        }
    }
}

val SleepStage.label: String
    get() = when (this) {
        SleepStage.Deep -> "Deep"
        SleepStage.Light -> "Light"
        SleepStage.Rem -> "REM"
        SleepStage.Awake -> "Awake"
    }
