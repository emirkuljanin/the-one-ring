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
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.activity_by_hour_description
import emirkuljanin.one.ring.ui.resources.activity_for_default
import emirkuljanin.one.ring.ui.resources.activity_for_unknown
import emirkuljanin.one.ring.ui.resources.activity_for_you
import emirkuljanin.one.ring.ui.resources.activity_none_that_day
import emirkuljanin.one.ring.ui.resources.activity_none_today
import emirkuljanin.one.ring.ui.resources.activity_trend_description
import emirkuljanin.one.ring.ui.resources.activity_trend_empty
import emirkuljanin.one.ring.ui.resources.today
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.uiText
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
internal val FOR_YOU = uiText(Res.string.activity_for_you)

/** For the rare case that the core didn't say whose details it used. */
internal val FOR_AN_UNKNOWN_PERSON = uiText(Res.string.activity_for_unknown)

/** Without them, upstream assumes this person. */
internal val FOR_THE_DEFAULT_PERSON = uiText(Res.string.activity_for_default)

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

private fun dayTitle(date: LocalDate, today: LocalDate) =
    if (date == today) uiText(Res.string.today) else date.shortLabel()

private val CaloriesFor.note: UiText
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
        isToday -> uiText(Res.string.activity_none_today)
        else -> uiText(Res.string.activity_none_that_day)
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
        description = uiText(
            Res.string.activity_by_hour_description,
            hours.count { it > 0 },
            hourLabel(busiest),
        ),
    )
}

private fun hourLabel(hour: Int) = "${hour.toString().padStart(2, '0')}:00"

private fun stepsTrend(window: List<LocalDate>, steps: List<Int?>, selected: LocalDate): StepsTrend {
    val known = steps.filterNotNull()
    val axis = ValueAxis.around(listOf(0f, (known.maxOrNull() ?: 0).coerceAtLeast(MIN_AXIS_STEPS).toFloat()))
    val emptyNote = uiText(Res.string.activity_trend_empty, ACTIVITY_DAYS).takeIf { known.isEmpty() }
    return StepsTrend(
        dates = window,
        bars = BarsModel(
            bars = window.zip(steps) { date, count -> Bar("${date.day}", listOfNotNull(count?.toFloat())) },
            max = axis.max,
            gridlines = axis.gridlines,
            selected = window.indexOf(selected),
            description = emptyNote ?: uiText(
                Res.string.activity_trend_description,
                ACTIVITY_DAYS,
                known.size,
                countLabel(known.min()),
                countLabel(known.max()),
            ),
        ),
        emptyNote = emptyNote,
    )
}
