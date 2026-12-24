package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.domain.reminders.Reminder
import emirkuljanin.one.ring.core.domain.reminders.renewReminderAt
import emirkuljanin.one.ring.core.domain.reminders.syncReminderAt
import emirkuljanin.one.ring.core.platform.PhoneNotifications
import emirkuljanin.one.ring.core.platform.ReminderText
import emirkuljanin.one.ring.core.settings.RingSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Keeps the phone's planned reminders right (docs/product.md → Reminders): every sync that works moves the next
 * one two days ahead. It only plans notifications: it never syncs, and nothing here reaches the ring.
 *
 * @param lastRingSyncAt `SyncStatusStore.lastRingSyncAt`. A sync that broke off doesn't count.
 * @param appExpiresAt when this install stops opening, or null if it doesn't.
 * @param textOf the words, in the language of the moment (ADR 0010: the texts live in `:composeApp`).
 */
@OptIn(ExperimentalTime::class)
class ReminderPlanner(
    private val notifications: PhoneNotifications,
    isOn: Flow<Boolean>,
    demoMode: Flow<Boolean?>,
    ringSettings: Flow<RingSettings>,
    lastRingSyncAt: Flow<Instant?>,
    private val appExpiresAt: () -> Instant?,
    private val textOf: suspend (Reminder) -> ReminderText,
    private val clock: Clock,
    private val timeZone: TimeZone,
) {
    /** When each reminder is due, or null for never. */
    private val plan: Flow<Map<Reminder, Instant?>> = combine(
        isOn,
        demoMode.filterNotNull(),
        ringSettings.map { it.ring != null },
        lastRingSyncAt,
    ) { isOn, isDemo, isPaired, lastSync ->
        mapOf(
            Reminder.SyncRing to
                lastSync?.takeIf { isOn && isPaired && !isDemo }?.let { syncReminderAt(it, timeZone) },
            Reminder.RenewApp to
                appExpiresAt().takeIf { isOn }?.let { renewReminderAt(it, timeZone) },
        )
    }.distinctUntilChanged()

    /** Runs for the life of the app. The first round also plans again what a restart or an update may have changed. */
    suspend fun keepPlanned() = plan.collect { times ->
        times.forEach { (reminder, at) ->
            when {
                at == null -> notifications.cancel(reminder)

                at > clock.now() -> notifications.schedule(reminder, at, textOf(reminder))

                // Its time has come: it's showing, was swiped away, or comes any moment. Never show it twice.
                else -> Unit
            }
        }
    }

    /**
     * For Android's worker, which can start late or in a new process: whether [reminder] is still right. A sync may
     * have worked in the meantime.
     */
    suspend fun isDue(reminder: Reminder): Boolean = plan.first()[reminder]?.let { it <= clock.now() } == true
}
