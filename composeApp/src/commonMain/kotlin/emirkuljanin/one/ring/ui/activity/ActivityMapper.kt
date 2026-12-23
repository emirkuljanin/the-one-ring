package emirkuljanin.one.ring.ui.activity

import emirkuljanin.one.ring.core.domain.model.ActivityDay
import emirkuljanin.one.ring.core.domain.model.CaloriesFor
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.ui.charts.Bar
import emirkuljanin.one.ring.ui.charts.BarsModel
import emirkuljanin.one.ring.ui.charts.ValueAxis
import emirkuljanin.one.ring.ui.components.DASH
import emirkuljanin.one.ring.ui.components.DayOption
import emirkuljanin.one.ring.ui.components.DayPicker
import emirkuljanin.one.ring.ui.components.countLabel
import emirkuljanin.one.ring.ui.components.distanceLabel
import emirkuljanin.one.ring.ui.components.kcalLabel
import emirkuljanin.one.ring.ui.components.motionCard
import emirkuljanin.one.ring.ui.components.shortLabel
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/** How far back the Activity tab goes, today included. */
internal const val ACTIVITY_DAYS = 14
private const val LABEL_HOURS = 6

/** The hourly axis reaches at least this, so a quiet day looks quiet. */
private const val MIN_AXIS_MET = 2f

/** The same for the steps axis. */
private const val MIN_AXIS_STEPS = 1_000

/** With the user's own details (Device → "Your details"). */
internal const val FOR_YOU =
    "Estimated from your movement and your details on the Device tab. The total includes a whole day at rest."

/** For the rare case that the core didn't say whose details it used. */
internal const val FOR_AN_UNKNOWN_PERSON = "Estimated from your movement. The total includes a whole day at rest."

/** Without them, upstream assumes this person. */
internal const val FOR_THE_DEFAULT_PERSON =
    "Estimated from your movement. Calories assume a 30-year-old man of 75 kg: add your details on the Device " +
        "tab. The total includes a whole day at rest."

/** Any of the last 14 days can be shown, also one without data. A [picked] date outside them falls back to today. */
internal fun activityContent(summary: Summary, picked: LocalDate?, today: LocalDate): ActivityUiState.Content {
    val byDate = summary.activityDays.associateBy { it.date }
    val window = (ACTIVITY_DAYS - 1 downTo 0).map { today.minus(DatePeriod(days = it)) }
    val newestFirst = window.reversed()
    val index = newestFirst.indexOf(picked).coerceAtLeast(0)
    return ActivityUiState.Content(
        picker = DayPicker(newestFirst.map { DayOption(it, dayTitle(it, today)) }, index),
        day = byDate[newestFirst[index]].toDetails(isToday = index == 0, caloriesFor = summary.caloriesFor),
        motion = motionCard(summary.activityDays, newestFirst[index], date = null),
        trend = stepsTrend(window, window.map { byDate[it]?.steps }, newestFirst[index]),
    )
}

private fun dayTitle(date: LocalDate, today: LocalDate) = if (date == today) "Today" else date.shortLabel()

private val CaloriesFor.note: String
    get() = when (this) {
        CaloriesFor.User -> FOR_YOU
        CaloriesFor.DefaultPerson -> FOR_THE_DEFAULT_PERSON
        CaloriesFor.Unknown -> FOR_AN_UNKNOWN_PERSON
    }

private fun ActivityDay?.toDetails(isToday: Boolean, caloriesFor: CaloriesFor) = DayDetails(
    steps = countLabel(this?.steps),
    activeKcal = kcalLabel(this?.activeKcal),
    totalKcal = kcalLabel(this?.totalKcal),
    distance = this?.distanceLabel() ?: DASH,
    note = when {
        this != null -> caloriesFor.note
        isToday -> "No activity for today yet: sync your ring"
        else -> "No activity for this day"
    },
    byHour = this?.intensityByHour?.takeIf { hours -> hours.any { it > 0 } }?.let(::hoursChart),
)

private fun hoursChart(hours: List<Double>): BarsModel {
    val axis = ValueAxis.around(listOf(0f, hours.max().toFloat().coerceAtLeast(MIN_AXIS_MET)))
    val busiest = hours.indexOf(hours.max())
    return BarsModel(
        bars = hours.mapIndexed { hour, met -> Bar(hourLabel(hour), listOf(met.toFloat())) },
        max = axis.max,
        gridlines = axis.gridlines,
        selected = null,
        labelled = hours.indices.step(LABEL_HOURS).toSet(),
        description = "Movement by the hour: ${hours.count { it > 0 }} hours with movement, " +
            "the most from ${hourLabel(busiest)}",
    )
}

private fun hourLabel(hour: Int) = "${hour.toString().padStart(2, '0')}:00"

private fun stepsTrend(window: List<LocalDate>, steps: List<Int?>, selected: LocalDate): StepsTrend {
    val known = steps.filterNotNull()
    val axis = ValueAxis.around(listOf(0f, (known.maxOrNull() ?: 0).coerceAtLeast(MIN_AXIS_STEPS).toFloat()))
    val emptyNote = "No steps in the last $ACTIVITY_DAYS days".takeIf { known.isEmpty() }
    return StepsTrend(
        dates = window,
        bars = BarsModel(
            bars = window.zip(steps) { date, count -> Bar("${date.day}", listOfNotNull(count?.toFloat())) },
            max = axis.max,
            gridlines = axis.gridlines,
            selected = window.indexOf(selected),
            description = emptyNote ?: (
                "Steps in the last $ACTIVITY_DAYS days: ${known.size} with data, " +
                    "from ${countLabel(known.min())} to ${countLabel(known.max())}"
                ),
        ),
        emptyNote = emptyNote,
    )
}
