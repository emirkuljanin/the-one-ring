package emirkuljanin.one.ring.android

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import emirkuljanin.one.ring.core.domain.reminders.Reminder
import emirkuljanin.one.ring.core.platform.ReminderText

/**
 * Shows a planned reminder (docs/product.md → Reminders), unless a sync has worked in the meantime or it is night.
 * It never connects to the ring. WorkManager creates it by class name, so it can take no constructor parameters of
 * ours.
 */
class ReminderWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as OneRingApplication
        showIfDue(inputData, isDue = app.container.reminderPlanner::isDueNow, show = app.phoneNotifications::show)
        return Result.success()
    }

    companion object {
        internal const val REMINDER = "reminder"
        internal const val TITLE = "title"
        internal const val BODY = "body"
    }
}

/** A reminder that a later version of the app no longer knows is dropped. */
internal suspend fun showIfDue(
    data: Data,
    isDue: suspend (Reminder) -> Boolean,
    show: (Reminder, ReminderText) -> Unit,
) {
    val reminder = Reminder.entries.find { it.name == data.getString(ReminderWorker.REMINDER) } ?: return
    val text = ReminderText(
        title = data.getString(ReminderWorker.TITLE).orEmpty(),
        body = data.getString(ReminderWorker.BODY).orEmpty(),
    )
    if (isDue(reminder)) show(reminder, text)
}
