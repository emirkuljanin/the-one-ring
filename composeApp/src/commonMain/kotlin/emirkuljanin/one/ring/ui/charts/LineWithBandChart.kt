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
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.asString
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
    val description: UiText,
    /** Index of the picked day, which is marked as in [BarsChart]. */
    val selected: Int? = null,
)

/** How strongly the band is tinted, here and in its legend mark. */
internal const val BAND_ALPHA = 0.18f

/** A daily line over the band of usual values. The picked day has a larger dot, or else the newest. */
@Composable
fun LineWithBandChart(model: LineModel, modifier: Modifier = Modifier) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val seriesColor = LocalChartColors.current.series
    val selectionColor = LocalChartColors.current.selection
    val pickedColor = MaterialTheme.colorScheme.primary
    val textStyle = chartTextStyle()
    val measurer = rememberTextMeasurer(cacheSize = LABEL_CACHE)
    val labels = ChartLabels(measurer, textStyle, gridlineTexts(model.axis.gridlines, model.axis.label))
    val pickedLabels = ChartLabels(measurer, textStyle.copy(color = pickedColor))
    val description = model.description.asString()

    Canvas(
        modifier.fillMaxWidth().height(chartHeight()).semantics { contentDescription = description },
    ) {
        val axis = model.axis
        val plot = plotArea(labels, axis.gridlines, model.points.size, axis.min, axis.max) ?: return@Canvas

        val picked = model.selected?.let { pickedColumn(it, plot, axis.min) }
        picked?.let { drawPickedFill(it, selectionColor) }
        drawGrid(axis.gridlines, labels, gridColor, plot)
        runsOf(model.points) { it.band }.forEach { run -> drawBand(run, plot, seriesColor) }
        picked?.let { drawPickedFrame(it, pickedColor) }
        runsOf(model.points) { it.value }.forEach { run -> drawLine(run, plot, seriesColor) }
        val large = model.selected ?: model.points.lastIndex
        model.points.getOrNull(large)?.value?.let {
            drawCircle(seriesColor, 4.dp.toPx(), Offset(plot.x(large), plot.y(it)))
        }

        val widest = model.points.maxOf { labels.measure(it.label).size.width }
        val every = labelStep(widest + 8.dp.toPx(), plot.slot)
        labelledDays(model.points.size, every, model.selected).forEach { i ->
            val style = if (i == model.selected) pickedLabels else labels
            drawXLabel(style.measure(model.points[i].label), plot.x(i))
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
