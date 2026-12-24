package emirkuljanin.one.ring.ui.status

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import emirkuljanin.one.ring.ui.text.asUiText
import emirkuljanin.one.ring.ui.theme.OneRingTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The whole Diagnostics screen, with each state of the "Last sync run" card. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class SyncRunCardTest {
    @get:Rule val compose = createComposeRule()

    private fun show(state: SyncRunUiState) = compose.setContent {
        OneRingTheme(darkTheme = false) {
            CoreStatusContent(CoreStatusPreviewData.content, onRetry = {}) {
                SyncRunCard(state)
                ConnectionTestCard(ConnectionTestUiState.Idle, onRun = {})
            }
        }
    }

    @Test
    fun aRunShowsWhoAskedWhenAndHowItEnded() {
        show(SyncRunUiState.Content(run("Manual · 06:00 · 3 h ago", "Skipped: demo data")))

        compose.onNodeWithText("Skipped: demo data").assertIsDisplayed()
        compose.onNodeWithText("Manual · 06:00 · 3 h ago").assertIsDisplayed()
        compose.onNodeWithText("None yet").assertIsDisplayed()
        compose.onNodeWithText("Last failed background sync").assertDoesNotExist()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun aFailedBackgroundRunStaysVisibleAfterLaterRuns() {
        show(
            SyncRunUiState.Content(
                last = run("App opened · 09:00 · just now", "Events synced: 0"),
                background = run("08:00 · 1 h ago", "Events synced: 5"),
                failedBackground = run("07:00 · 2 h ago", "Failed. Details: timed out: connect"),
            ),
        )

        compose.onNodeWithText("Last background sync").assertIsDisplayed()
        compose.onNodeWithText("08:00 · 1 h ago").assertIsDisplayed()
        compose.onNodeWithText("Last failed background sync").assertIsDisplayed()
        compose.onNodeWithText("Failed. Details: timed out: connect").assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    private fun run(title: String, outcome: String) = SyncRunUiState.Run(title.asUiText(), outcome.asUiText())

    @Test
    fun beforeTheFirstRunItSaysSo() {
        show(SyncRunUiState.Empty)

        compose.onNodeWithText("No sync recorded").assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }
}
