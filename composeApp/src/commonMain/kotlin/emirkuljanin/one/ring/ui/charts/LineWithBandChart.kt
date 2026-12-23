package emirkuljanin.one.ring.ui.charts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.theme.LocalChartColors

/** One day. A `null` [value] is a gap in the line, a `null` [band] a gap in the band. */
data class BandPoint(
    val label: String,
    val value: Float?,
    val band: ClosedFloatingPointRange<Float>?,
)

data class LineModel(
    val points: List<BandPoint>,
    val axis: ValueAxis,
    /** One sentence for screen readers. */
    val description: String,
)

/** How strongly the band is tinted, here and in its legend mark. */
internal const val BAND_ALPHA = 0.18f

/** A daily line over the band of usual values. The newest day has a larger dot. */
@Composable
fun LineWithBandChart(model: LineModel, modifier: Modifier = Modifier) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val seriesColor = LocalChartColors.current.series
    val labels = ChartLabels(rememberTextMeasurer(cacheSize = LABEL_CACHE), chartTextStyle(), model.axis.label)

    Canvas(
        modifier.fillMaxWidth().height(chartHeight()).semantics { contentDescription = model.description },
    ) {
        val axis = model.axis
        val plot = plotArea(labels, axis.gridlines, model.points.size, axis.min, axis.max) ?: return@Canvas

        drawGrid(axis.gridlines, labels, gridColor, plot)
        runsOf(model.points) { it.band }.forEach { run -> drawBand(run, plot, seriesColor) }
        runsOf(model.points) { it.value }.forEach { run -> drawLine(run, plot, seriesColor) }
        model.points.lastOrNull()?.value?.let {
            drawCircle(seriesColor, 4.dp.toPx(), Offset(plot.x(model.points.lastIndex), plot.y(it)))
        }

        val widest = model.points.maxOf { labels.measure(it.label).size.width }
        val every = labelStep(widest + 8.dp.toPx(), plot.slot)
        model.points.forEachIndexed { i, point ->
            // Counted from the right, so the newest day always has its label.
            if ((model.points.lastIndex - i) % every == 0) drawXLabel(labels.measure(point.label), plot.x(i))
        }
    }
}

/** Stretches of neighbouring days that all have a value, each as (index, value). */
internal fun <T : Any> runsOf(points: List<BandPoint>, value: (BandPoint) -> T?): List<List<Pair<Int, T>>> {
    val runs = mutableListOf<MutableList<Pair<Int, T>>>()
    points.forEachIndexed { i, point ->
        val here = value(point) ?: return@forEachIndexed
        if (runs.lastOrNull()?.last()?.first == i - 1) runs.last() += i to here else runs += mutableListOf(i to here)
    }
    return runs
}

/** Half a day wider than the line on both sides, so that a single day has a band too. */
private fun DrawScope.drawBand(run: List<Pair<Int, ClosedFloatingPointRange<Float>>>, plot: PlotArea, color: Color) =
    with(plot) {
        val (first, firstBand) = run.first()
        val (last, lastBand) = run.last()
        val path = Path().apply {
            moveTo(x(first) - slot / 2, y(firstBand.endInclusive))
            run.forEach { (i, band) -> lineTo(x(i), y(band.endInclusive)) }
            lineTo(x(last) + slot / 2, y(lastBand.endInclusive))
            lineTo(x(last) + slot / 2, y(lastBand.start))
            run.asReversed().forEach { (i, band) -> lineTo(x(i), y(band.start)) }
            lineTo(x(first) - slot / 2, y(firstBand.start))
            close()
        }
        drawPath(path, color.copy(alpha = BAND_ALPHA))
    }

/** A day between two gaps has no line to its neighbours, so every day also has a small dot. */
private fun DrawScope.drawLine(run: List<Pair<Int, Float>>, plot: PlotArea, color: Color) {
    val dots = run.map { (i, value) -> Offset(plot.x(i), plot.y(value)) }
    dots.zipWithNext { a, b -> drawLine(color, a, b, 2.dp.toPx(), StrokeCap.Round) }
    dots.forEach { drawCircle(color, 2.dp.toPx(), it) }
}
