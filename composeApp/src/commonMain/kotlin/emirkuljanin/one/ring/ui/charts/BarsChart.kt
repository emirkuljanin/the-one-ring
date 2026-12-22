package emirkuljanin.one.ring.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp

/**
 * One day. [values] stack from the bottom up; an empty list is a gap. A [partial] bar is drawn as an outline:
 * the real total is higher.
 */
data class Bar(
    val label: String,
    val values: List<Float>,
    val partial: Boolean = false,
)

/** Outline width of a partial bar, and of its legend mark. */
internal val PARTIAL_STROKE = 1.5.dp

data class BarsModel(
    val bars: List<Bar>,
    /** The value at the top of the axis. */
    val max: Float,
    /** Values that get a gridline and a label. */
    val gridlines: List<Int>,
    val selected: Int?,
    /** One sentence for screen readers. */
    val description: String,
)

/**
 * Daily bars, stacked when a bar has several values. [colors] match the order of [Bar.values].
 * Tapping anywhere in a day's column calls [onSelect] with its index.
 */
@Composable
fun BarsChart(model: BarsModel, colors: List<Color>, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val selectionColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val textStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val selectedStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface)
    val measurer = rememberTextMeasurer(cacheSize = LABEL_CACHE)
    val labels = ChartLabels(measurer, textStyle)
    val textScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val currentOnSelect by rememberUpdatedState(onSelect)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(170.dp * textScale)
            .semantics { contentDescription = model.description }
            .pointerInput(model, textStyle) {
                detectTapGestures { tap ->
                    val left = gutter(labels, model.gridlines, gap = 8.dp.toPx())
                    val index = ((tap.x - left) / ((size.width - left) / model.bars.size)).toInt()
                    if (tap.x >= left && index in model.bars.indices) currentOnSelect(index)
                }
            },
    ) {
        val left = gutter(labels, model.gridlines, gap = 8.dp.toPx())
        val labelHeight = labels.measure("0").size.height
        val top = labelHeight / 2f
        val bottom = size.height - labelHeight - 6.dp.toPx()
        val slot = (size.width - left) / model.bars.size
        if (slot <= 0f) return@Canvas
        val barWidth = (slot * 0.65f).coerceAtMost(24.dp.toPx())
        fun y(value: Float) = bottom - value / model.max * (bottom - top)

        model.selected?.let {
            drawRoundRect(
                selectionColor,
                Offset(left + it * slot, 0f),
                Size(slot, size.height),
                CornerRadius(4.dp.toPx()),
            )
        }
        drawGrid(model.gridlines, labels, gridColor, left, ::y)
        val widestLabel = model.bars.maxOf { labels.measure(it.label).size.width }
        val every = labelStep(widestLabel + 4.dp.toPx(), slot)
        model.bars.forEachIndexed { i, bar ->
            val centre = left + (i + 0.5f) * slot
            drawStack(bar, colors, centre - barWidth / 2, barWidth, ::y)
            // Counted from the right, so the newest day always has its label.
            if ((model.bars.lastIndex - i) % every == 0) {
                drawXLabel(measurer.measure(bar.label, if (i == model.selected) selectedStyle else textStyle), centre)
            }
        }
    }
}

/** Square at the baseline, rounded at the top end, with a small gap between the parts. */
private fun DrawScope.drawStack(bar: Bar, colors: List<Color>, x: Float, width: Float, y: (Float) -> Float) {
    val gap = 1.dp.toPx()
    val topPart = bar.values.indexOfLast { it > 0f }
    var below = 0f
    bar.values.forEachIndexed { i, value ->
        if (value > 0f) {
            val lower = y(below) - if (below > 0f) gap else 0f
            val upper = minOf(y(below + value), lower)
            // An outline is drawn on its path, so it needs half its width of room on every side.
            val inset = if (bar.partial) minOf(PARTIAL_STROKE.toPx() / 2, (lower - upper) / 2) else 0f
            val corner = if (i == topPart) CornerRadius(minOf(3.dp.toPx(), lower - upper)) else CornerRadius.Zero
            val part = RoundRect(
                Rect(x + inset, upper + inset, x + width - inset, lower - inset),
                topLeft = corner,
                topRight = corner,
            )
            drawPath(
                Path().apply {
                    addRoundRect(part)
                },
                colors[i],
                style = if (bar.partial) Stroke(PARTIAL_STROKE.toPx()) else Fill,
            )
            below += value
        }
    }
}
