package emirkuljanin.one.ring.ui.activity

import emirkuljanin.one.ring.core.domain.model.ActivityDay
import emirkuljanin.one.ring.core.domain.model.CaloriesFor
import emirkuljanin.one.ring.core.domain.model.Summary
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/** Sample states for previews and UI tests. All values are synthetic. */
internal object ActivityPreviewData {
    val today = LocalDate(2026, 12, 18)

    val empty: ActivityUiState = ActivityUiState.Empty("Not paired yet: pair your ring on the Device tab")
    val error: ActivityUiState = ActivityUiState.Error("couldn't decode the summary")
    val content: ActivityUiState = activityContent(summary(days()), picked = null, today)

    /** Before today's first sync. */
    val nothingToday: ActivityUiState = activityContent(summary(days().dropLast(1)), picked = null, today)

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
