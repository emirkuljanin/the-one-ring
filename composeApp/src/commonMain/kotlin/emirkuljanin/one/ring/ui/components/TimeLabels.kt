package emirkuljanin.one.ring.ui.components

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Emits now and then once a minute, for labels that show an age. */
internal fun everyMinute(): Flow<Unit> = flow {
    while (true) {
        emit(Unit)
        delay(1.minutes)
    }
}

/**
 * For states that follow the clock: they stop shortly after their screen is gone, and read the time again
 * as soon as it comes back: until then, the last value stays. The delay keeps them running through a rotation.
 */
internal val whileOnScreen: SharingStarted = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000)

/**
 * Emits when the date changes, for screens that say "last night" or end a window today.
 * [today] is read again on every tick, so it notices midnight within a minute.
 */
internal fun dayChanges(ticks: Flow<Unit>, today: () -> LocalDate): Flow<LocalDate> =
    ticks.map { today() }.distinctUntilChanged()

/** "06:00 · 3 h ago": the local time of a sync and its age. */
@OptIn(ExperimentalTime::class)
internal fun lastSyncLabel(at: Instant, now: Instant, timeZone: TimeZone): String =
    "${clockLabel(at.epochSeconds, timeZone)} · ${ageLabel(now - at)}"

/** "06:00": the local wall-clock time. */
@OptIn(ExperimentalTime::class)
internal fun clockLabel(unixS: Long, timeZone: TimeZone): String {
    val local = Instant.fromEpochSeconds(unixS).toLocalDateTime(timeZone)
    return "${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}"
}

private fun ageLabel(age: Duration): String = when {
    age.inWholeMinutes < 1 -> "just now"
    age.inWholeHours < 1 -> "${age.inWholeMinutes} min ago"
    age.inWholeHours < HOURS_SHOWN_AS_HOURS -> "${age.inWholeHours} h ago"
    else -> "${age.inWholeDays} days ago"
}

private const val HOURS_SHOWN_AS_HOURS = 48
