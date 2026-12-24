package emirkuljanin.one.ring.android

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import emirkuljanin.one.ring.core.domain.reminders.Reminder
import emirkuljanin.one.ring.core.platform.ReminderText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.ExperimentalTime

/** The reminders in Android's own hands: the planned job, the permission and what the notification says. */
@OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class AndroidPhoneNotificationsTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val notifications by lazy { AndroidPhoneNotifications(app) }
    private val text = ReminderText("Time to sync your ring", "Open the app near your ring.")

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(app)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun jobs(reminder: Reminder): List<WorkInfo> = WorkManager.getInstance(app)
        .getWorkInfosForUniqueWork("reminder-${reminder.name}").get(5, TimeUnit.SECONDS)

    private fun shown(): List<Notification> = shadowOf(manager).allNotifications

    @Test
    fun aNewPlanReplacesTheOldOne() = runTest {
        notifications.schedule(Reminder.SyncRing, Clock.System.now() + 1.days, text)
        notifications.schedule(Reminder.SyncRing, Clock.System.now() + 2.days, text)

        val job = jobs(Reminder.SyncRing).single()
        assertEquals(WorkInfo.State.ENQUEUED, job.state)
        val delay = job.initialDelayMillis
        assertTrue("$delay ms", delay in 2.days.inWholeMilliseconds - 60_000..2.days.inWholeMilliseconds + 1_000)
        assertTrue("one reminder doesn't touch the other", jobs(Reminder.RenewApp).isEmpty())
    }

    @Test
    fun theJobCarriesItsReminderAndWords() {
        val spec = reminderRequest(Reminder.SyncRing, 1.hours, text).workSpec

        assertEquals(ReminderWorker::class.java.name, spec.workerClassName)
        assertEquals("SyncRing", spec.input.getString("reminder"))
        assertEquals(text.title, spec.input.getString("title"))
        assertEquals(text.body, spec.input.getString("body"))
        val late = reminderRequest(Reminder.SyncRing, -1.hours, text).workSpec
        assertEquals("a time that has passed is now", 1_000, late.initialDelay)
    }

    @Test
    fun cancellingAndPlanningAgainTakeTheNotificationAway() = runTest {
        notifications.schedule(Reminder.SyncRing, Clock.System.now() + 1.days, text)
        notifications.show(Reminder.SyncRing, text)
        notifications.show(Reminder.RenewApp, text)
        assertEquals(2, shown().size)

        notifications.cancel(Reminder.SyncRing)
        assertEquals(WorkInfo.State.CANCELLED, jobs(Reminder.SyncRing).single().state)
        assertEquals(1, shown().size)

        notifications.schedule(Reminder.RenewApp, Clock.System.now() + 1.days, text)
        assertTrue(shown().isEmpty())
    }

    @Test
    fun theNotificationSaysWhatToDoAndOpensTheApp() {
        notifications.show(Reminder.SyncRing, text)

        val notification = shown().single()
        assertEquals(text.title, notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(text.body, notification.extras.getString(Notification.EXTRA_TEXT))
        assertEquals("Reminders", manager.getNotificationChannel(notification.channelId).name)
        val opened = shadowOf(notification.contentIntent).savedIntent.component?.className
        assertEquals(MainActivity::class.java.name, opened)
    }

    @Test
    @Config(qualifiers = "nb-rNO")
    fun thePhonesSettingsNameItInNorwegian() {
        notifications.show(Reminder.SyncRing, text)

        assertEquals("Påminnelser", manager.getNotificationChannel(shown().single().channelId).name)
    }

    @Test
    fun withoutPermissionNothingIsShown() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

        notifications.show(Reminder.SyncRing, text)

        assertTrue(shown().isEmpty())
    }

    /** An Activity like [MainActivity]: attached before it starts. */
    private fun screen(): ActivityController<ComponentActivity> {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java)
        notifications.attach(controller.get())
        return controller.setup()
    }

    /** Asks without blocking the main thread, which the dialog needs. */
    private fun ask(): Deferred<Boolean> {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(manager).setNotificationsEnabled(false)
        return CoroutineScope(Dispatchers.Unconfined).async { notifications.askToAllow() }.also { settle() }
    }

    private fun settle() = shadowOf(Looper.getMainLooper()).idle()

    private fun ComponentActivity.answer(result: Int) {
        val request = shadowOf(this).lastRequestedPermission
        assertEquals(listOf(Manifest.permission.POST_NOTIFICATIONS), request.requestedPermissions.toList())
        shadowOf(manager).setNotificationsEnabled(result == PackageManager.PERMISSION_GRANTED)
        @Suppress("DEPRECATION") // the way the phone's answer arrives
        onRequestPermissionsResult(request.requestCode, request.requestedPermissions, intArrayOf(result))
        settle()
    }

    @Test
    fun aNoToThePhonesQuestionIsANo() {
        val activity = screen().get()

        val refused = ask()
        assertFalse("waits for the dialog", refused.isCompleted)
        activity.answer(PackageManager.PERMISSION_DENIED)
        assertFalse(refused.getCompleted())
    }

    @Test
    fun aYesToThePhonesQuestionIsAYes() {
        val activity = screen().get()

        val allowed = ask()
        activity.answer(PackageManager.PERMISSION_GRANTED)
        assertTrue(allowed.getCompleted())
    }

    @Test
    fun closingTheAppWithTheDialogOpenIsANo() {
        val controller = screen()
        val asked = ask()

        controller.get().finish()
        controller.pause().stop().destroy()
        settle()

        assertFalse(asked.getCompleted())
    }

    /** It answers instead of waiting for a dialog that can't come. */
    @Test
    fun askingWithoutAScreenIsANo() {
        assertFalse(ask().getCompleted())
    }

    @Test
    fun switchedOffInTheSettingsIsNotAllowed() = runTest {
        assertTrue(notifications.isAllowed())

        shadowOf(manager).setNotificationsEnabled(false)
        assertFalse(notifications.isAllowed())
        assertFalse(notifications.askToAllow())
    }

    @Test
    fun aReminderThatIsNoLongerDueIsNotShown() = runTest {
        val job = reminderRequest(Reminder.SyncRing, 1.hours, text).workSpec.input
        var shown: Pair<Reminder, ReminderText>? = null

        showIfDue(job, isDue = { false }) { reminder, words -> shown = reminder to words }
        assertNull("a sync worked in the meantime", shown)

        showIfDue(job, isDue = { it == Reminder.SyncRing }) { reminder, words -> shown = reminder to words }
        assertEquals(Reminder.SyncRing to text, shown)
    }
}
