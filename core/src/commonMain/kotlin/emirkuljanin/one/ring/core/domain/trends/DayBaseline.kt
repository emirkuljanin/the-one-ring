package emirkuljanin.one.ring.core.domain.trends

import emirkuljanin.one.ring.core.domain.model.ActivityDay
import kotlinx.datetime.LocalDate

/** A value of a calendar day that has a usual range. [minHalfWidth] is as in [NightMetric]. */
enum class DayMetric(
    val minHalfWidth: Double,
    val of: (ActivityDay) -> Double?,
) {
    ActiveCalories(minHalfWidth = 25.0, of = { it.activeKcal?.toDouble() }),
    Steps(minHalfWidth = 500.0, of = { it.steps?.toDouble() }),
    ActiveHours(minHalfWidth = 1.0, of = { it.activeHours?.toDouble() }),
}

/** [date] against the days before it. A baseline works as for nights (docs/scores.md → Trends). */
fun dayAgainstEarlier(days: List<ActivityDay>, metric: DayMetric, date: LocalDate): TrendPoint {
    val valid = days.mapNotNull { day -> metric.of(day)?.let { day.date to it } }.sortedBy { it.first }
    return trendPoint(date, valid.find { it.first == date }?.second, valid, metric.minHalfWidth)
}
