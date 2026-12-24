package emirkuljanin.one.ring.core.platform

import emirkuljanin.one.ring.core.domain.reminders.Reminder
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import kotlin.coroutines.resume
import kotlin.time.Clock
import kotlin.time.DurationUnit
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * [PhoneNotifications] on iOS: local notifications, so no server and no Apple push service. iOS keeps the plan,
 * also while the app is closed or can't be opened any more. It needs no Activity-like object, so it lives in `:core`.
 */
@OptIn(ExperimentalTime::class)
class IosPhoneNotifications : PhoneNotifications {
    private val center get() = UNUserNotificationCenter.currentNotificationCenter()

    override suspend fun isAllowed(): Boolean = suspendCancellableCoroutine { waiting ->
        center.getNotificationSettingsWithCompletionHandler { settings ->
            waiting.resume(settings?.authorizationStatus == UNAuthorizationStatusAuthorized)
        }
    }

    /** iOS shows its dialog only once. After that it answers at once with what the user chose. */
    override suspend fun askToAllow(): Boolean = suspendCancellableCoroutine { waiting ->
        center.requestAuthorizationWithOptions(UNAuthorizationOptionAlert or UNAuthorizationOptionSound) { granted, _ ->
            waiting.resume(granted)
        }
    }

    override suspend fun schedule(reminder: Reminder, at: Instant, text: ReminderText) {
        cancel(reminder)
        val seconds = (at - Clock.System.now()).toDouble(DurationUnit.SECONDS).coerceAtLeast(SOONEST_S)
        val content = UNMutableNotificationContent().apply {
            setTitle(text.title)
            setBody(text.body)
            setSound(UNNotificationSound.defaultSound)
        }
        val trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(seconds, repeats = false)
        center.addNotificationRequest(
            UNNotificationRequest.requestWithIdentifier(reminder.name, content, trigger),
            withCompletionHandler = null,
        )
    }

    override suspend fun cancel(reminder: Reminder) {
        center.removePendingNotificationRequestsWithIdentifiers(listOf(reminder.name))
        center.removeDeliveredNotificationsWithIdentifiers(listOf(reminder.name))
    }

    private companion object {
        /** iOS refuses a time that isn't ahead. */
        const val SOONEST_S = 1.0
    }
}
