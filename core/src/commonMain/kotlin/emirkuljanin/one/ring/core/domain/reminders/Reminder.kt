package emirkuljanin.one.ring.core.domain.reminders

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration.Companion.hours
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** What the app can remind of (docs/product.md → Reminders). Scheduled by name, so don't rename one. */
enum class Reminder {
    /** No sync has worked for two days. The ring stores about three. */
    SyncRing,

    /** This install of the iPhone app stops opening in about two days. */
    RenewApp,
}

/**
 * Two days after the last sync that worked, or the morning after: at most 60 hours, and the ring stores about 72.
 * That is the plan. Android may deliver it hours later.
 */
@OptIn(ExperimentalTime::class)
internal fun syncReminderAt(lastRingSyncAt: Instant, timeZone: TimeZone): Instant =
    (lastRingSyncAt + SYNC_REMINDER_AFTER).inDaytime(timeZone)

/** Two days before the app stops opening, or the morning after: at least 36 hours are left. */
@OptIn(ExperimentalTime::class)
internal fun renewReminderAt(expiresAt: Instant, timeZone: TimeZone): Instant =
    (expiresAt - RENEW_REMINDER_BEFORE).inDaytime(timeZone)

/** A reminder never makes a sound at night: outside the day it waits for the next morning. */
@OptIn(ExperimentalTime::class)
internal fun Instant.inDaytime(timeZone: TimeZone): Instant {
    val local = toLocalDateTime(timeZone)
    val date = when {
        local.time < MORNING -> local.date
        local.time >= EVENING -> local.date.plus(1, DateTimeUnit.DAY)
        else -> return this
    }
    return date.atTime(MORNING).toInstant(timeZone)
}

private val SYNC_REMINDER_AFTER = 48.hours
private val RENEW_REMINDER_BEFORE = 48.hours
private val MORNING = LocalTime(hour = 9, minute = 0)
private val EVENING = LocalTime(hour = 21, minute = 0)
