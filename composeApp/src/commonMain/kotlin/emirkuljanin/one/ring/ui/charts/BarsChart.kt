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
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.theme.LocalChartColors

/**
 * One day or hour. [values] stack from the bottom up; an empty list is a gap. A [partial] bar is drawn as an outline:
 * the real total is higher.
 */
data class Bar(
    val label: String,
    val values: List<Float>,
    val partial: Boolean = false,
)

/** Outline width of a partial bar, and of its legend mark. */
internal val PARTIAL_STROKE = 1.5.dp

/** Frame of the picked day, and how far it reaches below the bars. It has to end above the labels. */
private val PICKED_STROKE = 1.5.dp
private val PICKED_BELOW = 3.dp

data class BarsModel(
    val bars: List<Bar>,
    /** The value at the top of the axis. */
    val max: Float,
    /** Values that get a gridline and a label. */
    val gridlines: List<Int>,
    val selected: Int?,
    /** Bars that get a label. `null`: as many as fit, the newest day always. */
    val labelled: Set<Int>? = null,
    /** One sentence for screen readers. */
    val description: String,
)

/**
 * Bars per day or hour, stacked when a bar has several values. [colors] match the order of [Bar.values].
 * Tapping anywhere in a bar's column calls [onSelect] with its index.
 */
@Composable
fun BarsChart(model: BarsModel, colors: List<Color>, onSelect: (Int) -> Unit = {}, modifier: Modifier = Modifier) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val selectionColor = LocalChartColors.current.selection
    val textStyle = chartTextStyle()
    val pickedColor = MaterialTheme.colorScheme.primary
    val selectedStyle = textStyle.copy(color = pickedColor)
    val measurer = rememberTextMeasurer(cacheSize = LABEL_CACHE)
    val labels = ChartLabels(measurer, textStyle)
    val currentOnSelect by rememberUpdatedState(onSelect)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(chartHeight())
            .semantics { contentDescription = model.description }
            .pointerInput(model, textStyle) {
                detectTapGestures { tap ->
                    val left = gutter(labels, model.gridlines)
                    val index = ((tap.x - left) / ((size.width - left) / model.bars.size)).toInt()
                    if (tap.x >= left && index in model.bars.indices) currentOnSelect(index)
                }
            },
    ) {
        val plot = plotArea(labels, model.gridlines, model.bars.size, min = 0f, model.max) ?: return@Canvas
        val barWidth = barWidth(plot.slot)

        val picked = model.selected?.let {
            Rect(Offset(plot.left + it * plot.slot, 0f), Size(plot.slot, plot.y(0f) + PICKED_BELOW.toPx()))
        }
        // The fill is pale so that every mark stays visible on it. The frame is what shows the pick.
        picked?.let { drawPicked(it, selectionColor, Fill) }
        drawGrid(model.gridlines, labels, gridColor, plot)
        picked?.let { drawPicked(it.deflate(PICKED_STROKE.toPx() / 2), pickedColor, Stroke(PICKED_STROKE.toPx())) }
        val widestLabel = model.bars.maxOf { labels.measure(it.label).size.width }
        val every = labelStep(widestLabel + 4.dp.toPx(), plot.slot)
        model.bars.forEachIndexed { i, bar ->
            val centre = plot.x(i)
            drawStack(bar, colors, centre - barWidth / 2, barWidth, plot::y)
            // Counted from the right, so the newest day always has its label.
            if (model.labelled?.contains(i) ?: ((model.bars.lastIndex - i) % every == 0)) {
                drawXLabel(measurer.measure(bar.label, if (i == model.selected) selectedStyle else textStyle), centre)
            }
        }
    }
}

private fun DrawScope.drawPicked(column: Rect, color: Color, style: DrawStyle) =
    drawRoundRect(color, column.topLeft, column.size, CornerRadius(4.dp.toPx()), style)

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
