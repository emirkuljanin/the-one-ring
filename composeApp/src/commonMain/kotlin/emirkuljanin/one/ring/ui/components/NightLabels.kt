package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.core.data.NoDataReason
import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

// Wording and formatting that every screen about nights shares.

/** Stands for a value that wasn't measured. */
internal const val DASH = "—"

private const val MINUTES_PER_HOUR = 60

// Day and month names are shortened to three letters.
private const val SHORT_NAME_CHARS = 3

internal const val NO_NIGHTS_YET = "No nights yet: wear your ring to sleep, then sync"

internal fun NoDataReason.message(): String = when (this) {
    NoDataReason.NotPaired -> "Not paired yet: pair your ring on the Device tab"
    NoDataReason.NotSynced -> "No data yet: sync your ring"
}

/** "Last night", or "Night to Mon 14 Dec" for any wake date but today's. */
internal fun nightTitle(wakeDate: LocalDate, today: LocalDate): String =
    if (wakeDate == today) "Last night" else "Night to ${wakeDate.shortLabel()}"

internal fun formatDuration(totalMinutes: Int): String =
    "${totalMinutes / MINUTES_PER_HOUR} h ${totalMinutes % MINUTES_PER_HOUR} min"

internal fun minutesLabel(minutes: Double?): String = minutes?.let { formatDuration(it.roundToInt()) } ?: DASH

/** "45 min", and "1 h 5 min" from an hour on: for parts of a night and for differences. */
internal fun shortMinutesLabel(minutes: Double): String =
    minutes.roundToInt().let { if (it < MINUTES_PER_HOUR) "$it min" else formatDuration(it) }

internal fun percentLabel(percent: Double?): String = percent?.let { "${it.roundToInt()} %" } ?: DASH

/** "Sun 14 Dec", without platform date formatters. */
internal fun LocalDate.shortLabel(): String {
    fun String.cap3() = take(SHORT_NAME_CHARS).lowercase().replaceFirstChar { it.uppercase() }
    return "${dayOfWeek.name.cap3()} $day ${month.name.cap3()}"
}
