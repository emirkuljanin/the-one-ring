package emirkuljanin.one.ring.ui.heart

import emirkuljanin.one.ring.core.domain.model.HourHeartRate
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.trends.NightMetric
import emirkuljanin.one.ring.core.domain.trends.TrendPoint
import emirkuljanin.one.ring.core.domain.trends.nightlyTrend
import emirkuljanin.one.ring.ui.charts.BandPoint
import emirkuljanin.one.ring.ui.charts.LineModel
import emirkuljanin.one.ring.ui.charts.RangeBar
import emirkuljanin.one.ring.ui.charts.RangeBarsModel
import emirkuljanin.one.ring.ui.charts.ValueAxis
import emirkuljanin.one.ring.ui.components.compare
import emirkuljanin.one.ring.ui.components.label
import emirkuljanin.one.ring.ui.components.newestPoint
import emirkuljanin.one.ring.ui.components.nightTitle
import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

private const val TREND_NIGHTS = 30
private const val HOURS_PER_DAY = 24
private const val LABEL_HOURS = 6

internal val loadingHours = TodayByHour(chart = null, note = "Loading…")

/** [mainSleeps] must not be empty. */
internal fun heartContent(mainSleeps: List<Night>, today: LocalDate, hours: TodayByHour) = HeartUiState.Content(
    night = nightTitle(mainSleeps.last().wakeDate, today),
    restingHr = metricTrend(mainSleeps, NightMetric.RestingHr, today),
    hrv = metricTrend(mainSleeps, NightMetric.Hrv, today),
    today = hours,
)

private fun metricTrend(mainSleeps: List<Night>, metric: NightMetric, today: LocalDate): MetricTrend {
    val trend = nightlyTrend(mainSleeps, metric, today, TREND_NIGHTS)
    val points = trend.map { BandPoint(it.wakeDate.day.toString(), it.value?.toFloat(), it.band()) }
    val values = points.mapNotNull { it.value }
    val chart = if (values.isEmpty()) {
        null
    } else {
        val bands = points.mapNotNull { it.band }.flatMap { listOf(it.start, it.endInclusive) }
        LineModel(points, ValueAxis.around(values + bands), description(trend.mapNotNull { it.value }, metric))
    }
    return MetricTrend(
        latest = newestPoint(mainSleeps, metric).compare(metric),
        chart = chart,
        hasBand = points.any { it.band != null },
        note = if (chart == null) "No values in the last $TREND_NIGHTS nights" else null,
    )
}

private fun TrendPoint.band() =
    baseline?.let { (it.median - it.halfWidth).toFloat()..(it.median + it.halfWidth).toFloat() }

private fun description(values: List<Double>, metric: NightMetric): String {
    val name = when (metric) {
        NightMetric.RestingHr -> "Resting heart rate"
        NightMetric.Hrv -> "Heart rate variability"
    }
    return "$name in the last $TREND_NIGHTS nights: ${values.size} with data, " +
        "from ${metric.label(values.min())} to ${metric.label(values.max())}"
}

internal fun Result<List<HourHeartRate>>.toTodayByHour(): TodayByHour = fold(
    onSuccess = { hours ->
        if (hours.isEmpty()) {
            TodayByHour(chart = null, note = "No heart rate for today yet: sync your ring")
        } else {
            TodayByHour(hoursChart(hours), note = null)
        }
    },
    onFailure = { TodayByHour(chart = null, note = "Couldn't read today's heart rate") },
)

private fun hoursChart(hours: List<HourHeartRate>): RangeBarsModel {
    val byHour = hours.associateBy { it.hour }
    val low = hours.minOf { it.lowBpm }
    val high = hours.maxOf { it.highBpm }
    return RangeBarsModel(
        bars = List(HOURS_PER_DAY) { hour ->
            byHour[hour]?.let { RangeBar(it.lowBpm.toFloat(), it.highBpm.toFloat(), it.medianBpm.toFloat()) }
        },
        labels = (0 until HOURS_PER_DAY step LABEL_HOURS).associateWith { "${it.toString().padStart(2, '0')}:00" },
        axis = ValueAxis.around(listOf(low.toFloat(), high.toFloat())),
        description = "Heart rate today by the hour: ${hours.size} with data, " +
            "from ${low.roundToInt()} to ${high.roundToInt()} bpm",
    )
}
