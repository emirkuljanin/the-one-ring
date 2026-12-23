package emirkuljanin.one.ring.ui.shell

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.lifecycle.Lifecycle
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.testing.FakeKeyVault
import emirkuljanin.one.ring.ui.App
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Opening the app starts a sync, in the whole app with a paired ring. When it's due is `OpenSyncTest`'s subject. */
@OptIn(ExperimentalTestApi::class, ExperimentalTime::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class SyncWhenOpenedTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Volatile private var passed = Duration.ZERO
    private val clock = object : Clock {
        override fun now(): Instant = UiTestSupport.clock.now() + passed
    }

    /** Every sync asks for the key once. There is none, so it ends there. */
    private val syncs = AtomicInteger()
    private val vault = object : KeyVault by FakeKeyVault() {
        override suspend fun load(serial: String): String? {
            syncs.incrementAndGet()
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

    @Test
    fun openingTheAppAndComingBackSyncButNotOnThePairingScreen() {
        val paths = UiTestSupport.tempPaths()
        runBlocking {
            val before = UiTestSupport.demoContainer(paths)
            before.settings.pairedRing.save(
                PairedRing("FAKE00001234", "00:11:22:33:44:55", Instant.fromEpochSeconds(1_799_000_000)),
                keyNeedsBackup = false,
            )
            checkNotNull(before.appScope.coroutineContext[Job]).cancelAndJoin()
        }
        compose.setContent { App(UiTestSupport.demoContainer(paths, clock = clock, keyVault = vault)) }
        compose.waitUntil(10_000) { syncs.get() == 1 }

        compose.onNode(hasText("Device") and hasClickAction()).performClick()
        compose.onNodeWithText("Pair ring").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasText("Find my ring"), timeoutMillis = 10_000)
        leaveAndReturn()

        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntilAtLeastOneExists(hasText("Sync now"), timeoutMillis = 10_000)
        leaveAndReturn()

        compose.waitUntil(10_000) { syncs.get() >= 2 }
        assertEquals("the pairing screen needs the ring for itself", 2, syncs.get())
    }
}
