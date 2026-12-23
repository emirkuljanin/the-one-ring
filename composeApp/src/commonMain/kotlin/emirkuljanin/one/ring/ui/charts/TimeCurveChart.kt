package emirkuljanin.one.ring.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.asString
import emirkuljanin.one.ring.ui.theme.LocalChartColors

/** [at] is a fraction (0–1) of the time axis. */
data class CurvePoint(
    val at: Float,
    val value: Float,
)

data class CurveModel(
    /** Each is drawn as one line. Between them nothing was measured. */
    val stretches: List<List<CurvePoint>>,
    val axis: ValueAxis,
    val ticks: List<AxisTick>,
    /** One sentence for screen readers. */
    val description: UiText,
)

/** Values over a night or some days, on a true time axis. */
@Composable
fun TimeCurveChart(model: CurveModel, modifier: Modifier = Modifier) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val seriesColor = LocalChartColors.current.series
    val gridlines = gridlineTexts(model.axis.gridlines, model.axis.label)
    val labels = ChartLabels(rememberTextMeasurer(cacheSize = LABEL_CACHE), chartTextStyle(), gridlines)
    val description = model.description.asString()

    Canvas(
        modifier.fillMaxWidth().height(chartHeight()).semantics { contentDescription = description },
    ) {
        val axis = model.axis
        val plot = plotArea(labels, axis.gridlines, slots = 1, axis.min, axis.max) ?: return@Canvas
        fun offset(point: CurvePoint) = Offset(plot.left + point.at * plot.slot, plot.y(point.value))

        drawGrid(axis.gridlines, labels, gridColor, plot)
        model.stretches.forEach { stretch ->
            val dots = stretch.map(::offset)
            // A lone sample has no line.
            if (dots.size == 1) drawCircle(seriesColor, 2.dp.toPx(), dots.single())
            val path = Path().apply {
                moveTo(dots.first().x, dots.first().y)
                dots.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(
                path,
                seriesColor,
                style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
        drawTimeTicks(model.ticks, labels, plot.left)
    }
}
