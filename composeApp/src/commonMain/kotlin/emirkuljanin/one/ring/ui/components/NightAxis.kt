package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.ui.charts.AxisTick
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private const val SECONDS_PER_HOUR = 3600L
private const val SECONDS_PER_MINUTE = 60L
private const val TICK_EVERY_HOURS = 2

/** Every second full hour on the wall clock, also in time zones that are off by half an hour. */
@OptIn(ExperimentalTime::class)
internal fun hourTicks(start: Long, end: Long, timeZone: TimeZone): List<AxisTick> {
    fun local(unixS: Long) = Instant.fromEpochSeconds(unixS).toLocalDateTime(timeZone)
    val intoHour = local(start).let { it.minute * SECONDS_PER_MINUTE + it.second }
    val firstFullHour = start + (SECONDS_PER_HOUR - intoHour) % SECONDS_PER_HOUR
    return (firstFullHour..end step SECONDS_PER_HOUR)
        .filter { local(it).hour % TICK_EVERY_HOURS == 0 }
        .map { AxisTick(clockLabel(it, timeZone), (it - start).fractionOf(end - start)) }
}

internal fun Long.fractionOf(whole: Long): Float = (toDouble() / whole).toFloat()
