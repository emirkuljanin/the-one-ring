package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.ui.charts.AxisTick
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private const val SECONDS_PER_HOUR = 3600L
private const val SECONDS_PER_MINUTE = 60L
private const val TICK_EVERY_HOURS = 2

/**
 * Every second full hour on the wall clock, also in time zones that are off by half an hour. An hour that comes twice
 * because the clocks go back is labelled once.
 */
@OptIn(ExperimentalTime::class)
internal fun hourTicks(start: Long, end: Long, timeZone: TimeZone): List<AxisTick> {
    fun local(unixS: Long) = Instant.fromEpochSeconds(unixS).toLocalDateTime(timeZone)
    val intoHour = local(start).let { it.minute * SECONDS_PER_MINUTE + it.second }
    val firstFullHour = start + (SECONDS_PER_HOUR - intoHour) % SECONDS_PER_HOUR
    val evenHours = (firstFullHour..end step SECONDS_PER_HOUR).filter { local(it).hour % TICK_EVERY_HOURS == 0 }
    return evenHours
        .filterIndexed { index, at -> index == 0 || local(at).hour != local(evenHours[index - 1]).hour }
        .map { AxisTick(clockLabel(it, timeZone), (it - start).fractionOf(end - start)) }
}

/** The start of every day, with the day of the month like on the trend charts. */
@OptIn(ExperimentalTime::class)
internal fun dayTicks(start: Long, end: Long, timeZone: TimeZone): List<AxisTick> {
    val firstDate = Instant.fromEpochSeconds(start).toLocalDateTime(timeZone).date
    return generateSequence(firstDate) { it.plus(DatePeriod(days = 1)) }
        .map { it to it.atStartOfDayIn(timeZone).epochSeconds }
        .dropWhile { (_, at) -> at < start }
        .takeWhile { (_, at) -> at <= end }
        .map { (date, at) -> AxisTick(date.day.toString(), (at - start).fractionOf(end - start)) }
        .toList()
}

internal fun Long.fractionOf(whole: Long): Float = (toDouble() / whole).toFloat()
