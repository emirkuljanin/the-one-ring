package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.domain.reminders.Reminder
import emirkuljanin.one.ring.core.domain.reminders.inDaytime
import emirkuljanin.one.ring.core.domain.reminders.renewReminderAt
import emirkuljanin.one.ring.core.domain.reminders.syncReminderAt
import emirkuljanin.one.ring.core.platform.PhoneNotifications
import emirkuljanin.one.ring.core.platform.ReminderText
import emirkuljanin.one.ring.core.settings.RingSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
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

    private val rounds = MutableStateFlow(0)

    /**
     * Plans everything again, though nothing here has changed. For every time the app comes to the front: the user may
     * have allowed notifications in the phone's settings, and the phone may have refused a plan until then.
     */
    fun planAgain() = rounds.update { it + 1 }

    /** Runs for the life of the app. The first round also plans again what a restart or an update may have changed. */
    suspend fun keepPlanned() = combine(plan, rounds) { times, _ -> times }.collect(::apply)

    /** Plans once and returns when that's done. For iOS, which pauses the app right after a background sync. */
    suspend fun planNow() = apply(plan.first())

    private suspend fun apply(times: Map<Reminder, Instant?>) = times.forEach { (reminder, at) ->
        when {
            at == null -> notifications.cancel(reminder)

            at > clock.now() -> notifications.schedule(reminder, at, textOf(reminder))

            // Its time has come: it's showing, was swiped away, or comes any moment. Never show it twice.
            else -> Unit
        }
    }

    /**
     * For Android's worker, which can start hours late, or early when the phone's clock was set back: whether to show
     * [reminder] now. If this isn't the moment, it's planned again: for its own time, or for the morning when it's
     * night. One that is no longer right, because a sync has worked in the meantime, is dropped.
     */
    suspend fun isDueNow(reminder: Reminder): Boolean {
        val at = plan.first()[reminder] ?: return false
        val now = clock.now()
        val moment = maxOf(at, now).inDaytime(timeZone)
        if (moment > now) notifications.schedule(reminder, moment, textOf(reminder))
        return moment <= now
    }
}
