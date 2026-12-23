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
        show(SyncRunUiState.Content("Background · 06:00 · 3 h ago".asUiText(), "Skipped: demo data".asUiText()))

        compose.onNodeWithText("Skipped: demo data").assertIsDisplayed()
        compose.onNodeWithText("Background · 06:00 · 3 h ago").assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun beforeTheFirstRunItSaysSo() {
        show(SyncRunUiState.Empty)

        compose.onNodeWithText("No sync recorded").assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }
}
