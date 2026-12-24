package emirkuljanin.one.ring.core.platform

import emirkuljanin.one.ring.core.domain.reminders.Reminder
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** The words of a notification. They show on the lock screen: never a reading, a serial or anything about the key. */
data class ReminderText(
    val title: String,
    val body: String,
)

/**
 * The phone's notifications, planned ahead, so they come even when the app isn't running.
 * - Android: `AndroidPhoneNotifications` in `:androidApp` (WorkManager, and an Activity to ask for permission).
 * - iOS: `IosPhoneNotifications` in `:core`. iOS itself keeps the plan and shows them.
 */
@OptIn(ExperimentalTime::class)
interface PhoneNotifications {
    /** Whether the phone would show one now. The user can change that in the phone's settings at any time. */
    suspend fun isAllowed(): Boolean

    /** Asks the user if the phone still lets us ask. Returns what [isAllowed] says after that. */
    suspend fun askToAllow(): Boolean

    /** Plans [reminder] for [at], in place of an earlier plan, and takes one that is already showing away. */
    suspend fun schedule(reminder: Reminder, at: Instant, text: ReminderText)

    /** Drops the plan, and takes a notification that is already showing away. */
    suspend fun cancel(reminder: Reminder)
}

/** The default where no platform implementation is wired, such as in previews: nothing is allowed or planned. */
@OptIn(ExperimentalTime::class)
class UnavailablePhoneNotifications : PhoneNotifications {
    override suspend fun isAllowed() = false

    override suspend fun askToAllow() = false

    override suspend fun schedule(reminder: Reminder, at: Instant, text: ReminderText) = Unit

    override suspend fun cancel(reminder: Reminder) = Unit
}
