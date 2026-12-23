package emirkuljanin.one.ring.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.trends.NightMetric
import emirkuljanin.one.ring.core.domain.trends.TrendPoint
import emirkuljanin.one.ring.core.domain.trends.newestNight
import emirkuljanin.one.ring.core.domain.trends.nightlyTrend
import emirkuljanin.one.ring.ui.charts.BAND_ALPHA
import emirkuljanin.one.ring.ui.charts.BandPoint
import emirkuljanin.one.ring.ui.charts.LineModel
import emirkuljanin.one.ring.ui.charts.LineWithBandChart
import emirkuljanin.one.ring.ui.charts.ValueAxis
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.metric_breathing_rate
import emirkuljanin.one.ring.ui.resources.metric_deep_sleep
import emirkuljanin.one.ring.ui.resources.metric_efficiency
import emirkuljanin.one.ring.ui.resources.metric_hrv
import emirkuljanin.one.ring.ui.resources.metric_rem_sleep
import emirkuljanin.one.ring.ui.resources.metric_resting_hr
import emirkuljanin.one.ring.ui.resources.metric_skin_temperature
import emirkuljanin.one.ring.ui.resources.metric_spo2
import emirkuljanin.one.ring.ui.resources.trend_description
import emirkuljanin.one.ring.ui.resources.trend_each_night
import emirkuljanin.one.ring.ui.resources.trend_no_values
import emirkuljanin.one.ring.ui.resources.trend_usual_range
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.asString
import emirkuljanin.one.ring.ui.text.uiText
import emirkuljanin.one.ring.ui.theme.LocalChartColors
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

internal const val METRIC_TREND_NIGHTS = 30

/** One night's value, the newest or the picked one, and the 30 nights up to today. */
data class MetricTrend(
    val latest: UsualComparison,
    /** `null` when there's nothing to draw: [note] says why. */
    val chart: LineModel?,
    val note: UiText?,
    val hasBand: Boolean,
)

/** [mainSleeps] must not be empty. */
internal fun metricTrend(mainSleeps: List<Night>, metric: NightMetric, today: LocalDate): MetricTrend {
    val trend = nightlyTrend(mainSleeps, metric, today, METRIC_TREND_NIGHTS)
    val points = trend.map { BandPoint(it.date.day.toString(), it.value?.toFloat(), it.band(metric)) }
    val values = points.mapNotNull { it.value }
    val chart = if (values.isEmpty()) {
        null
    } else {
        val bands = points.mapNotNull { it.band }.flatMap { listOf(it.start, it.endInclusive) }
        val axis = ValueAxis.around(values + bands, metric.max.toFloat())
        LineModel(points, axis, description(trend.mapNotNull { it.value }, metric))
    }
    return MetricTrend(
        latest = newestNight(mainSleeps, metric).compare(metric),
        chart = chart,
        note = if (chart == null) uiText(Res.string.trend_no_values, METRIC_TREND_NIGHTS) else null,
        hasBand = points.any { it.band != null },
    )
}

private fun TrendPoint.band(metric: NightMetric) = baseline?.let {
    (it.median - it.halfWidth).toFloat()..(it.median + it.halfWidth).coerceAtMost(metric.max).toFloat()
}

private fun description(values: List<Double>, metric: NightMetric): UiText {
    val name = when (metric) {
        NightMetric.RestingHr -> Res.string.metric_resting_hr
        NightMetric.Hrv -> Res.string.metric_hrv
        NightMetric.Spo2 -> Res.string.metric_spo2
        NightMetric.SkinTemperature -> Res.string.metric_skin_temperature
        NightMetric.BreathingRate -> Res.string.metric_breathing_rate
        NightMetric.Efficiency -> Res.string.metric_efficiency
        NightMetric.DeepSleep -> Res.string.metric_deep_sleep
        NightMetric.RemSleep -> Res.string.metric_rem_sleep
    }
    return uiText(
        Res.string.trend_description,
        uiText(name),
        METRIC_TREND_NIGHTS,
        values.size,
        metric.label(values.min()),
        metric.label(values.max()),
    )
}

/** The chart with its legend, or the note that replaces it. */
@Composable
internal fun TrendChart(trend: MetricTrend) {
    trend.note?.let { Text(it.asString(), style = MaterialTheme.typography.bodyMedium) }
    trend.chart?.let {
        LineWithBandChart(it)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendItem(stringResource(Res.string.trend_each_night)) { Mark(alpha = 1f) }
            if (trend.hasBand) LegendItem(stringResource(Res.string.trend_usual_range)) { Mark(BAND_ALPHA) }
        }
    }
}

@Composable
private fun Mark(alpha: Float) =
    Box(Modifier.size(12.dp).background(LocalChartColors.current.series.copy(alpha = alpha), RoundedCornerShape(3.dp)))
