package emirkuljanin.one.ring.ui.activity

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.core.domain.model.ActivityDay
import emirkuljanin.one.ring.core.domain.model.CaloriesFor
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.ui.components.message
import emirkuljanin.one.ring.ui.components.whileReading
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/** Sample states for previews and UI tests. All values are synthetic. */
internal object ActivityPreviewData {
    val today = LocalDate(2026, 12, 18)
    private val yesterday = LocalDate(2026, 12, 17)

    val empty: ActivityUiState = ActivityUiState.Empty(NoDataReason.NotPaired.message())
    val error: ActivityUiState = ActivityUiState.Error(RingError.Query("couldn't decode the summary").whileReading())
    val content: ActivityUiState = activityContent(summary(days()), picked = null, today)

    /** Before today's first sync. */
    val nothingToday: ActivityUiState = activityContent(summary(days().dropLast(1)), picked = null, today)

    /** Yesterday, which is over: busier than usual, but with the movement in fewer hours. */
    val fullDay: ActivityUiState = activityContent(summary(days().map(::busyYesterday)), yesterday, today)

    private fun busyYesterday(day: ActivityDay) = if (day.date != yesterday) {
        day
    } else {
        day.copy(
            steps = 9_800,
            activeKcal = 450,
            distanceM = 7_467.6,
            intensityByHour = day.intensityByHour.mapIndexed { hour, met -> if (hour == 12) 0.2 else met },
        )
    }

    fun summary(days: List<ActivityDay>, caloriesFor: CaloriesFor = CaloriesFor.DefaultPerson) =
        Summary(emptyList(), null, activityDays = days, caloriesFor = caloriesFor)

    /** 20 days without one of them, five days ago. */
    fun days(): List<ActivityDay> = (19 downTo 0).filter { it != 5 }.map { day(it) }

    fun day(daysAgo: Int, steps: Int = 5_200 + daysAgo * 1_700 % 6_000): ActivityDay = ActivityDay(
        date = today.minus(DatePeriod(days = daysAgo)),
        steps = steps,
        activeKcal = 420,
        totalKcal = 2_170,
        distanceM = steps * 0.762,
        intensityByHour = List(24) { hour ->
            when (hour) {
                in 0..6, 23 -> 0.0
                8, 17 -> 1.6
                12 -> 0.9
                18 -> 3.4
                else -> 0.2 + hour % 3 * 0.1
            }
        },
    )
}
