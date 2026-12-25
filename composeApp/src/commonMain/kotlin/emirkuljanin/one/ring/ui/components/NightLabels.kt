package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.date_short
import emirkuljanin.one.ring.ui.resources.date_with_year
import emirkuljanin.one.ring.ui.resources.last_night
import emirkuljanin.one.ring.ui.resources.month_apr
import emirkuljanin.one.ring.ui.resources.month_aug
import emirkuljanin.one.ring.ui.resources.month_dec
import emirkuljanin.one.ring.ui.resources.month_feb
import emirkuljanin.one.ring.ui.resources.month_jan
import emirkuljanin.one.ring.ui.resources.month_jul
import emirkuljanin.one.ring.ui.resources.month_jun
import emirkuljanin.one.ring.ui.resources.month_mar
import emirkuljanin.one.ring.ui.resources.month_may
import emirkuljanin.one.ring.ui.resources.month_nov
import emirkuljanin.one.ring.ui.resources.month_oct
import emirkuljanin.one.ring.ui.resources.month_sep
import emirkuljanin.one.ring.ui.resources.night_to
import emirkuljanin.one.ring.ui.resources.no_nights_yet
import emirkuljanin.one.ring.ui.resources.not_paired_yet
import emirkuljanin.one.ring.ui.resources.not_synced_yet
import emirkuljanin.one.ring.ui.resources.unit_hours_minutes
import emirkuljanin.one.ring.ui.resources.unit_minutes
import emirkuljanin.one.ring.ui.resources.unit_percent
import emirkuljanin.one.ring.ui.resources.weekday_fri
import emirkuljanin.one.ring.ui.resources.weekday_mon
import emirkuljanin.one.ring.ui.resources.weekday_sat
import emirkuljanin.one.ring.ui.resources.weekday_sun
import emirkuljanin.one.ring.ui.resources.weekday_thu
import emirkuljanin.one.ring.ui.resources.weekday_tue
import emirkuljanin.one.ring.ui.resources.weekday_wed
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import org.jetbrains.compose.resources.StringResource
import kotlin.math.roundToInt

// Wording and formatting that every screen about nights shares.

/** Stands for a value that wasn't measured. */
internal val DASH: UiText = UiText.Plain("—")

private const val MINUTES_PER_HOUR = 60

internal val NO_NIGHTS_YET: UiText get() = uiText(Res.string.no_nights_yet)

internal fun NoDataReason.message(): UiText = when (this) {
    NoDataReason.NotPaired -> uiText(Res.string.not_paired_yet)
    NoDataReason.NotSynced -> uiText(Res.string.not_synced_yet)
}

/** "Last night", or "Night to Mon 14 Dec" for any wake date but today's. */
internal fun nightTitle(wakeDate: LocalDate, today: LocalDate): UiText =
    if (wakeDate == today) uiText(Res.string.last_night) else uiText(Res.string.night_to, wakeDate.shortLabel())

internal fun formatDuration(totalMinutes: Int): UiText =
    uiText(Res.string.unit_hours_minutes, totalMinutes / MINUTES_PER_HOUR, totalMinutes % MINUTES_PER_HOUR)

internal fun minutesLabel(minutes: Double?): UiText = minutes?.let { formatDuration(it.roundToInt()) } ?: DASH

/** "45 min", and "1 h 5 min" from an hour on: for parts of a night and for differences. */
internal fun shortMinutesLabel(minutes: Double): UiText = minutes.roundToInt().let {
    if (it < MINUTES_PER_HOUR) uiText(Res.string.unit_minutes, it) else formatDuration(it)
}

internal fun percentLabel(percent: Double?): UiText =
    percent?.let { uiText(Res.string.unit_percent, it.roundToInt()) } ?: DASH

/** "Sun 14 Dec", without platform date formatters. */
internal fun LocalDate.shortLabel(): UiText =
    uiText(Res.string.date_short, uiText(dayOfWeek.shortName), day, uiText(month.shortName))

/** [shortLabel], with the year unless it's this one: a date a year ahead would look like today. */
internal fun LocalDate.shortLabel(today: LocalDate): UiText = if (year == today.year) {
    shortLabel()
} else {
    uiText(Res.string.date_with_year, uiText(dayOfWeek.shortName), day, uiText(month.shortName), year)
}

private val DayOfWeek.shortName: StringResource
    get() = when (this) {
        DayOfWeek.MONDAY -> Res.string.weekday_mon
        DayOfWeek.TUESDAY -> Res.string.weekday_tue
        DayOfWeek.WEDNESDAY -> Res.string.weekday_wed
        DayOfWeek.THURSDAY -> Res.string.weekday_thu
        DayOfWeek.FRIDAY -> Res.string.weekday_fri
        DayOfWeek.SATURDAY -> Res.string.weekday_sat
        DayOfWeek.SUNDAY -> Res.string.weekday_sun
    }

private val monthNames = listOf(
    Res.string.month_jan,
    Res.string.month_feb,
    Res.string.month_mar,
    Res.string.month_apr,
    Res.string.month_may,
    Res.string.month_jun,
    Res.string.month_jul,
    Res.string.month_aug,
    Res.string.month_sep,
    Res.string.month_oct,
    Res.string.month_nov,
    Res.string.month_dec,
)

private val Month.shortName: StringResource get() = monthNames[ordinal]
