package emirkuljanin.one.ring.core.platform

import emirkuljanin.one.ring.core.domain.reminders.Reminder
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionList
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject
import kotlin.coroutines.resume
import kotlin.time.Clock
import kotlin.time.DurationUnit
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * [PhoneNotifications] on iOS: local notifications, so no server and no Apple push service. iOS keeps the plan,
 * also while the app is closed. Whether one still comes after the install has expired is untested. It needs no
 * Activity-like object, so it lives in `:core`.
 */
@OptIn(ExperimentalTime::class)
class IosPhoneNotifications : PhoneNotifications {
    private val center get() = UNUserNotificationCenter.currentNotificationCenter()

    /** Without it, iOS shows nothing while the app is open. Kept in a property, because iOS holds it weakly. */
    private val showsInFront = object : NSObject(), UNUserNotificationCenterDelegateProtocol {
        override fun userNotificationCenter(
            center: UNUserNotificationCenter,
            willPresentNotification: UNNotification,
            withCompletionHandler: (UNNotificationPresentationOptions) -> Unit,
        ) = withCompletionHandler(
            UNNotificationPresentationOptionBanner or
                UNNotificationPresentationOptionList or
                UNNotificationPresentationOptionSound,
        )
    }

    init {
        center.delegate = showsInFront
    }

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
        // Not cancel(): iOS removes a plan later, on another thread, and could take the new one. Adding replaces it.
        center.removeDeliveredNotificationsWithIdentifiers(listOf(reminder.name))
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
