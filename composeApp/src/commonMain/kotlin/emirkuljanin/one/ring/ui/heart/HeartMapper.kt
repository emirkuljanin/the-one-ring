package emirkuljanin.one.ring.ui.heart

import emirkuljanin.one.ring.core.domain.model.HourHeartRate
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.trends.NightMetric
import emirkuljanin.one.ring.ui.charts.RangeBar
import emirkuljanin.one.ring.ui.charts.RangeBarsModel
import emirkuljanin.one.ring.ui.charts.ValueAxis
import emirkuljanin.one.ring.ui.components.metricTrend
import emirkuljanin.one.ring.ui.components.nightTitle
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.heart_today_description
import emirkuljanin.one.ring.ui.resources.heart_today_empty
import emirkuljanin.one.ring.ui.resources.heart_today_failed
import emirkuljanin.one.ring.ui.resources.heart_today_loading
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

private const val HOURS_PER_DAY = 24
private const val LABEL_HOURS = 6

internal val loadingHours = TodayByHour(chart = null, note = uiText(Res.string.heart_today_loading))

/** [mainSleeps] must not be empty. */
internal fun heartContent(mainSleeps: List<Night>, today: LocalDate, hours: TodayByHour) = HeartUiState.Content(
    night = nightTitle(mainSleeps.last().wakeDate, today),
    restingHr = metricTrend(mainSleeps, NightMetric.RestingHr, today),
    hrv = metricTrend(mainSleeps, NightMetric.Hrv, today),
    today = hours,
)

internal fun Result<List<HourHeartRate>>.toTodayByHour(): TodayByHour = fold(
    onSuccess = { hours ->
        if (hours.isEmpty()) {
            TodayByHour(chart = null, note = uiText(Res.string.heart_today_empty))
        } else {
            TodayByHour(hoursChart(hours), note = null)
        }
    },
    onFailure = { TodayByHour(chart = null, note = uiText(Res.string.heart_today_failed)) },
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
        description = uiText(
            Res.string.heart_today_description,
            hours.size,
            low.roundToInt(),
            high.roundToInt(),
        ),
    )
}
