package emirkuljanin.one.ring.ui.reminders

import emirkuljanin.one.ring.core.domain.reminders.Reminder
import emirkuljanin.one.ring.core.platform.ReminderText
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.reminder_renew_body
import emirkuljanin.one.ring.ui.resources.reminder_renew_title
import emirkuljanin.one.ring.ui.resources.reminder_sync_body
import emirkuljanin.one.ring.ui.resources.reminder_sync_title
import org.jetbrains.compose.resources.getString

/** The words of a notification, in the phone's language. `getString` needs no screen, so it works in the background. */
internal suspend fun reminderText(reminder: Reminder): ReminderText = when (reminder) {
    Reminder.SyncRing -> ReminderText(
        title = getString(Res.string.reminder_sync_title),
        body = getString(Res.string.reminder_sync_body),
    )

    Reminder.RenewApp -> ReminderText(
        title = getString(Res.string.reminder_renew_title),
        body = getString(Res.string.reminder_renew_body),
    )
}
