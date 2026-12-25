package emirkuljanin.one.ring.ui.shell

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.lifecycle.Lifecycle
import emirkuljanin.one.ring.core.domain.reminders.Reminder
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.SyncRecord
import emirkuljanin.one.ring.core.settings.SyncRunResult
import emirkuljanin.one.ring.core.settings.SyncTrigger
import emirkuljanin.one.ring.core.testing.FakeKeyVault
import emirkuljanin.one.ring.core.testing.FakePhoneNotifications
import emirkuljanin.one.ring.ui.App
import emirkuljanin.one.ring.ui.AppContainer
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Opening the app starts a sync and plans the reminders, in the whole app with a paired ring. When a sync is due is
 * `OpenSyncTest`'s subject.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalTime::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class SyncWhenOpenedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Volatile private var passed = Duration.ZERO
    private val clock = object : Clock {
        override fun now(): Instant = UiTestSupport.clock.now() + passed
    }

    /** When each sync asked for the key. There is none, so it ends there. */
    private val syncs = CopyOnWriteArrayList<Duration>()
    private val vault = object : KeyVault by FakeKeyVault() {
        override suspend fun load(serial: String): String? {
            syncs += passed
            return null
        }
    }

    /** Another app was in front for a few minutes. */
    private fun leaveAndReturn() {
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        passed += 5.minutes
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()
    }

    /** The screen is restored after turning the phone (same [container]) or after Android ended the app (a new one). */
    private fun restoreAfterFiveMinutes(container: AppContainer) {
        passed += 5.minutes
        compose.activityRule.scenario.recreate()
        show(container)
    }

    /**
     * Not the rule's own `setContent`: that one works only once, and a restored Activity needs it again.
     * The sync starts once the first screen is laid out, which `waitUntil` alone doesn't bring about.
     */
    private fun show(container: AppContainer) {
        compose.activityRule.scenario.onActivity { it.setContent { App(container) } }
        compose.waitForIdle()
    }

    /** The settings files of a phone that is paired. */
    private fun pairedPaths(more: suspend (AppContainer) -> Unit = {}) = UiTestSupport.tempPaths().also { paths ->
        runBlocking {
            val before = UiTestSupport.demoContainer(paths)
            before.settings.pairedRing.save(
                PairedRing("FAKE00001234", "00:11:22:33:44:55", Instant.fromEpochSeconds(1_799_000_000)),
                keyNeedsBackup = false,
            )
            more(before)
            end(before)
        }
    }

    /** Lets go of the settings files, as when Android ends the app. */
    private suspend fun end(container: AppContainer) =
        checkNotNull(container.appScope.coroutineContext[Job]).cancelAndJoin()

    private fun goBack() {
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun openingTheAppAndComingBackSyncButNotOnThePairingScreen() {
        val paths = pairedPaths()
        val container = UiTestSupport.demoContainer(paths, clock = clock, keyVault = vault)
        show(container)
        compose.waitUntil(10_000) { syncs.size == 1 }

        compose.onNode(hasText("Device") and hasClickAction()).performClick()
        compose.onNodeWithText("Pair ring").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasText("Find my ring"), timeoutMillis = 10_000)
        leaveAndReturn()
        restoreAfterFiveMinutes(container)
        compose.waitUntilAtLeastOneExists(hasText("Find my ring"), timeoutMillis = 10_000)
        runBlocking { end(container) }
        val restarted = UiTestSupport.demoContainer(paths, clock = clock, keyVault = vault)
        restoreAfterFiveMinutes(restarted)
        compose.waitUntilAtLeastOneExists(hasText("Find my ring"), timeoutMillis = 10_000)
        assertTrue(restarted.openSync.screenNeedsRing.value)

        goBack()
        compose.waitUntilAtLeastOneExists(hasText("Sync now"), timeoutMillis = 10_000)
        leaveAndReturn()

        compose.waitUntil(10_000) { 20.minutes in syncs }
        assertEquals("the pairing screen needs the ring for itself", listOf(Duration.ZERO, 20.minutes), syncs.toList())
    }

    @Test
    fun pairingAndTheKeyScreensNeedTheRing() {
        val container = UiTestSupport.demoContainer(pairedPaths(), clock = clock, keyVault = vault)
        val openSync = container.openSync
        show(container)
        compose.onNode(hasText("Device") and hasClickAction()).performClick()
        compose.waitUntilAtLeastOneExists(hasText("Back up") and isEnabled(), timeoutMillis = 10_000)

        for (button in listOf("Pair ring", "Back up", "Import")) {
            compose.onNodeWithText(button).performScrollTo().performClick()
            compose.waitForIdle()
            assertTrue(button, openSync.screenNeedsRing.value)
            goBack()
            assertFalse(button, openSync.screenNeedsRing.value)
        }
    }

    /** Android opened the app on top of itself, on Today, and that one was closed again. */
    @Test
    fun comingBackLooksAtTheOpenScreenAgain() {
        val container = UiTestSupport.demoContainer(pairedPaths(), clock = clock, keyVault = vault)
        show(container)
        compose.onNode(hasText("Device") and hasClickAction()).performClick()
        compose.onNodeWithText("Pair ring").performScrollTo().performClick()
        compose.waitForIdle()

        container.openSync.onScreenShown(needsRing = false)
        leaveAndReturn()

        assertTrue(container.openSync.screenNeedsRing.value)
    }

    @Test
    fun comingBackPlansTheRemindersAgain() {
        val paths = pairedPaths {
            val synced = SyncRunResult(SyncRunResult.Kind.Synced)
            it.settings.syncStatus.record(SyncRecord(clock.now(), SyncTrigger.Manual, synced, ringSynced = true))
            it.settings.reminders.setOn(true)
        }
        val notifications = FakePhoneNotifications()
        show(UiTestSupport.demoContainer(paths, clock = clock, keyVault = vault, phoneNotifications = notifications))
        compose.waitUntil(10_000) { Reminder.SyncRing in notifications.planned }

        // Blocked and allowed again in the phone's settings, and the plan got lost.
        notifications.planned.clear()
        leaveAndReturn()

        compose.waitUntil(10_000) { Reminder.SyncRing in notifications.planned }
    }
}
