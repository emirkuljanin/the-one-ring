package emirkuljanin.one.ring.ui.shell

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.App
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The whole app in demo mode: real navigation, ViewModels and the SummaryRepository, over
 * synthetic data pinned to a fixed date. This is the closest JVM test to "open the app".
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class AppShellTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun opensOnTodayWithDemoData() {
        compose.setContent { App(UiTestSupport.demoContainer()) }
        compose.waitUntilAtLeastOneExists(hasText("Last night"), timeoutMillis = 10_000)
        compose.onNodeWithText("Demo data").assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun deviceTabLeadsToDiagnostics() {
        compose.setContent { App(UiTestSupport.demoContainer()) }
        compose.onNode(hasText("Device") and hasClickAction()).performClick()
        // "Last sync" loads from the (demo) database in the background: wait so the golden is stable.
        compose.waitUntilAtLeastOneExists(hasText("Last sync: 06:00 · 3 h ago"), timeoutMillis = 10_000)
        compose.waitUntilAtLeastOneExists(hasText("Battery · 05:48 · 3 h ago"), timeoutMillis = 10_000)
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)

        compose.onNodeWithText("Diagnostics").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasText("ring-bridge 0.1.0"), timeoutMillis = 10_000)
        compose.waitUntilAtLeastOneExists(hasText("No sync recorded"), timeoutMillis = 10_000)
        compose.waitUntilAtLeastOneExists(hasText("Readings: 42,600 · 52 bpm · movement 0.6"), timeoutMillis = 10_000)
    }

    @Test
    fun syncNowRunsADemoSyncThroughTheCoordinator() {
        val paths = UiTestSupport.tempPaths()
        compose.setContent { App(UiTestSupport.demoContainer(paths)) }
        compose.onNode(hasText("Device") and hasClickAction()).performClick()
        compose.waitUntilAtLeastOneExists(hasText("Last sync: 06:00 · 3 h ago"), timeoutMillis = 10_000)

        compose.onNodeWithText("Sync now").performScrollTo().performClick()

        // DemoRingCore walks auth → setup → time → sync with short real delays.
        compose.waitUntilAtLeastOneExists(hasText("Events synced: 240"), timeoutMillis = 15_000)
        compose.onNodeWithText("Last sync: 09:00 · just now").performScrollTo().assertIsDisplayed()

        // Windows can't replace a file that is being read, so the record would be lost: open Diagnostics after it.
        compose.waitUntil(10_000) { File(paths.settingsDir, "sync_status.preferences_pb").exists() }
        compose.onNodeWithText("Diagnostics").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasText("Manual · 09:00 · just now"), timeoutMillis = 10_000)
    }

    @Test
    fun pairingStartsWithTurningOffDemoData() {
        compose.setContent { App(UiTestSupport.demoContainer()) }
        compose.onNode(hasText("Device") and hasClickAction()).performClick()
        compose.onNodeWithText("Pair ring").performScrollTo().performClick()

        compose.onNodeWithText("Turn off demo data").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Find my ring"), timeoutMillis = 10_000)
        compose.onNode(hasText("Device") and hasClickAction()).assertIsSelected()

        // The whole app follows: no made-up nights without a ring.
        compose.onNode(hasText("Today") and hasClickAction()).performClick()
        compose.waitUntilAtLeastOneExists(
            hasText("Not paired yet: pair your ring on the Device tab"),
            timeoutMillis = 10_000,
        )
    }

    @Test
    fun aDoubleTapOpensPairingOnce() {
        compose.setContent { App(UiTestSupport.demoContainer()) }
        compose.onNode(hasText("Device") and hasClickAction()).performClick()
        val pairRing = compose.onNodeWithText("Pair ring").performScrollTo()
        compose.mainClock.autoAdvance = false // both taps land before the next screen covers the card
        pairRing.performClick()
        pairRing.performClick()
        compose.mainClock.autoAdvance = true
        compose.waitUntilAtLeastOneExists(hasText("Turn off demo data"), timeoutMillis = 10_000)

        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

        compose.onNodeWithText("Diagnostics").assertExists()
    }

    @Test
    fun theSleepTabShowsLastNight() {
        compose.setContent { App(UiTestSupport.demoContainer()) }
        compose.onNode(hasText("Sleep") and hasClickAction()).performClick()
        compose.waitUntilAtLeastOneExists(hasContentDescription("Previous night"), timeoutMillis = 10_000)
        compose.onNodeWithText("Demo data").assertIsDisplayed()

        compose.onNode(hasContentDescription("Previous night") and hasClickAction()).performClick()
        compose.waitUntilAtLeastOneExists(hasText("Night to Thu 17 Dec"), timeoutMillis = 10_000)
    }

    @Test
    fun theHeartTabShowsTrendsAndTodaysHours() {
        compose.setContent { App(UiTestSupport.demoContainer()) }
        compose.onNode(hasText("Heart") and hasClickAction()).performClick()
        // 09:00 in the test clock: midnight to nine.
        compose.waitUntilAtLeastOneExists(
            hasContentDescription("Heart rate today by the hour: 10 with data", substring = true),
            timeoutMillis = 10_000,
        )
        compose.onNodeWithText("Demo data").assertIsDisplayed()
    }

    @Test
    fun theSpo2TabShowsTheCurve() {
        compose.setContent { App(UiTestSupport.demoContainer()) }
        compose.onNode(hasText("Oxygen") and hasClickAction()).performClick()
        compose.waitUntilAtLeastOneExists(
            hasContentDescription("Blood oxygen from", substring = true),
            timeoutMillis = 10_000,
        )
        compose.onNodeWithText("Demo data").assertIsDisplayed()
    }

    @Test
    fun theActivityTabShowsTodayAndPicksADay() {
        compose.setContent { App(UiTestSupport.demoContainer()) }
        compose.onNode(hasText("Activity") and isSelectable()).performClick()
        compose.waitUntilAtLeastOneExists(hasContentDescription("Previous day"), timeoutMillis = 10_000)
        compose.onNodeWithText("Demo data").assertIsDisplayed()

        compose.onNode(hasContentDescription("Previous day") and hasClickAction()).performClick()
        compose.waitUntilAtLeastOneExists(hasText("Thu 17 Dec"), timeoutMillis = 10_000)
    }

    @Test
    fun savingYourDetailsReturnsToTheDeviceTab() {
        compose.setContent { App(UiTestSupport.demoContainer()) }
        compose.onNode(hasText("Device") and hasClickAction()).performClick()
        compose.onNodeWithText("Your details").performScrollTo().performClick()
        compose.waitUntilAtLeastOneExists(hasText("Weight in kg"), timeoutMillis = 10_000)
        compose.onNode(hasText("Weight in kg") and hasSetTextAction()).performTextInput("62.5")
        compose.onNode(hasText("Birth year") and hasSetTextAction()).performTextInput("1985")
        compose.onNodeWithText("Female").performClick()
        compose.onNodeWithText("Save").performClick()

        compose.waitUntilAtLeastOneExists(hasText("Sync now"), timeoutMillis = 10_000)
        compose.onNode(hasText("Activity") and isSelectable()).performClick()
        compose.waitUntilAtLeastOneExists(hasText("your details on the Device tab", substring = true), 10_000)
    }
}
