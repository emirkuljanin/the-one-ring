package emirkuljanin.one.ring.android

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import emirkuljanin.one.ring.core.domain.reminders.Reminder
import emirkuljanin.one.ring.core.platform.PhoneNotifications
import emirkuljanin.one.ring.core.platform.ReminderText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * [PhoneNotifications] for Android. The plan is one WorkManager job per reminder, which survives a restart of the
 * phone, and [ReminderWorker] shows it. Android may deliver it a little late, to save battery.
 *
 * App-scoped (owned by [OneRingApplication]); [MainActivity] attaches the launcher that asks for permission.
 */
@OptIn(ExperimentalTime::class)
class AndroidPhoneNotifications(private val context: Context) : PhoneNotifications {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private var launcher: ActivityResultLauncher<String>? = null
    private var pending: CompletableDeferred<Unit>? = null
    private val requests = Mutex()

    /** Call from `onCreate`, before the Activity is started (an ActivityResult rule). */
    fun attach(activity: ComponentActivity) {
        val own = activity.registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            pending?.complete(Unit)
        }
        launcher = own
        activity.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    if (launcher === own) launcher = null // a newer Activity may have attached (rotation)
                    // Closed for good, with the dialog open: nobody is left to answer it.
                    if (activity.isFinishing) pending?.complete(Unit)
                }
            },
        )
    }

    /** False too when only this channel is switched off in the settings. */
    override suspend fun isAllowed(): Boolean = manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    /** Android 13 and newer ask, at most twice. Older ones allow notifications until the user switches them off. */
    override suspend fun askToAllow(): Boolean = requests.withLock {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasPermission()) request()
        isAllowed()
    }

    private fun hasPermission() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Returns at once when no Activity is attached: there's no screen to ask on. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun request() {
        val answered = CompletableDeferred<Unit>()
        pending = answered
        try {
            // On Main, where onDestroy clears the launcher, so it can't vanish in between.
            val launched = withContext(Dispatchers.Main) {
                launcher?.launch(Manifest.permission.POST_NOTIFICATIONS) != null
            }
            if (launched) answered.await()
        } finally {
            pending = null
        }
    }

    override suspend fun schedule(reminder: Reminder, at: Instant, text: ReminderText) {
        manager.cancel(reminder.name, NOTIFICATION_ID)
        val request = reminderRequest(reminder, delay = at - Clock.System.now(), text)
        WorkManager.getInstance(context)
            .enqueueUniqueWork(workName(reminder), ExistingWorkPolicy.REPLACE, request)
    }

    override suspend fun cancel(reminder: Reminder) {
        manager.cancel(reminder.name, NOTIFICATION_ID)
        WorkManager.getInstance(context).cancelUniqueWork(workName(reminder))
    }

    /** Only [ReminderWorker] calls it. Does nothing while the phone blocks notifications. */
    fun show(reminder: Reminder, text: ReminderText) {
        if (!hasPermission()) return
        // Making a channel again only updates its name, for a new phone language. The user's own choices stay.
        val name = context.getString(R.string.reminder_channel)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, name, NotificationManager.IMPORTANCE_DEFAULT))
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(text.title)
            .setContentText(text.body)
            .setStyle(Notification.BigTextStyle().bigText(text.body))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        manager.notify(reminder.name, NOTIFICATION_ID, notification)
    }

    /** Opening the app also starts a sync (`OpenSync`). SINGLE_TOP: an app that is already open stays as it is. */
    private fun openApp(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    companion object {
        /** Don't rename it: the user's settings for these notifications hang on it. */
        internal const val CHANNEL = "reminders"

        /** One per reminder: the name of the reminder is the tag. */
        internal const val NOTIFICATION_ID = 1

        internal fun workName(reminder: Reminder) = "reminder-${reminder.name}"
    }
}

/**
 * The job behind one planned reminder. The words travel with it, so the worker needs no translations. It starts up
 * to a second late, never early: the worker drops a reminder whose time hasn't come.
 */
internal fun reminderRequest(reminder: Reminder, delay: Duration, text: ReminderText): OneTimeWorkRequest =
    OneTimeWorkRequestBuilder<ReminderWorker>()
        .setInitialDelay(delay.inWholeSeconds.coerceAtLeast(0) + 1, TimeUnit.SECONDS)
        .setInputData(
            workDataOf(
                ReminderWorker.REMINDER to reminder.name,
                ReminderWorker.TITLE to text.title,
                ReminderWorker.BODY to text.body,
            ),
        )
        .build()
