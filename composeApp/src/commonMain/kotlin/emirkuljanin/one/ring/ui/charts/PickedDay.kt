package emirkuljanin.one.ring.ui.charts

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Frame of the picked day, and how far it reaches below the plot. It has to end above the labels. */
private val PICKED_STROKE = 1.5.dp
private val PICKED_BELOW = 3.dp

/** The column of a picked day. [lowest] is the value at the bottom of the plot. */
internal fun DrawScope.pickedColumn(index: Int, plot: PlotArea, lowest: Float) =
    Rect(Offset(plot.left + index * plot.slot, 0f), Size(plot.slot, plot.y(lowest) + PICKED_BELOW.toPx()))

/** Goes under everything else. It's pale so that every mark stays visible on it: the frame shows the pick. */
internal fun DrawScope.drawPickedFill(column: Rect, color: Color) = drawPicked(column, color, Fill)

/** Goes over the gridlines. */
internal fun DrawScope.drawPickedFrame(column: Rect, color: Color) =
    drawPicked(column.deflate(PICKED_STROKE.toPx() / 2), color, Stroke(PICKED_STROKE.toPx()))

private fun DrawScope.drawPicked(column: Rect, color: Color, style: DrawStyle) =
    drawRoundRect(color, column.topLeft, column.size, CornerRadius(4.dp.toPx()), style)

/**
 * Which of [count] days get a label: every [every]-th, counted from the right so that the newest always has one.
 * A [selected] day always has one too, in place of any that would run into it.
 */
internal fun labelledDays(count: Int, every: Int, selected: Int?): List<Int> = (0 until count).filter { day ->
    when (selected) {
        null -> (count - 1 - day) % every == 0
        day -> true
        else -> (count - 1 - day) % every == 0 && abs(day - selected) >= every
    }
}
