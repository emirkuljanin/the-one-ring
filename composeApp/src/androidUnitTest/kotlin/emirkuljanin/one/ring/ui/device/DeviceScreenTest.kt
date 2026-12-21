package emirkuljanin.one.ring.ui.device

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import emirkuljanin.one.ring.ui.theme.OneRingTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Sync card's states: syncing (button disabled, live stage) and a failed run (error + retry). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class DeviceScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun show(card: SyncCard, onSyncNow: () -> Unit = {}) {
        // The spinners are indeterminate animations: freeze the clock so the golden is stable.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            OneRingTheme(darkTheme = false) {
                DeviceContent(DeviceUiState(isDemo = false, sync = card), onSyncNow = onSyncNow, onDiagnostics = {})
            }
        }
        compose.mainClock.advanceTimeBy(FRAME_MS)
    }

    @Test
    fun syncingShowsTheStageAndDisablesTheButton() {
        show(
            SyncCard(
                isSyncing = true,
                progress = "Downloading · 120 events",
                lastSync = "06:00 · 3 h ago",
                result = null,
                resultIsError = false,
            ),
        )

        compose.onNodeWithText("Downloading · 120 events").assertIsDisplayed()
        compose.onNodeWithText("Sync now").assertIsNotEnabled()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun aFailedSyncShowsTheReasonAndCanBeRetried() {
        var syncs = 0
        show(
            SyncCard(
                isSyncing = false,
                progress = null,
                lastSync = "Never",
                result = "Bluetooth permission is needed to sync",
                resultIsError = true,
            ),
            onSyncNow = { syncs++ },
        )

        compose.onNodeWithText("Bluetooth permission is needed to sync").assertIsDisplayed()
        compose.onNodeWithText("Last sync: Never").assertIsDisplayed()
        compose.onNodeWithText("Sync now").assertIsEnabled().performClick()
        assertEquals(1, syncs)
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun aBusyTapShowsANoticeNextToTheLastResult() {
        show(
            SyncCard(
                isSyncing = false,
                progress = null,
                lastSync = "06:00 · 3 h ago",
                result = "Synced 240 events",
                resultIsError = false,
                notice = "The ring is busy with another task: try again in a moment",
            ),
        )

        compose.onNodeWithText("Synced 240 events").assertIsDisplayed()
        compose.onNodeWithText("The ring is busy with another task: try again in a moment").assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    private companion object {
        const val FRAME_MS = 16L
    }
}
