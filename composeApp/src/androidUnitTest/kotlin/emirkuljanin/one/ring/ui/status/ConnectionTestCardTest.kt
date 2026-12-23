package emirkuljanin.one.ring.ui.status

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import emirkuljanin.one.ring.ui.text.asUiText
import emirkuljanin.one.ring.ui.theme.OneRingTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Diagnostics → "Test connection": idle (tap runs it), running, and both kinds of answer. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class ConnectionTestCardTest {
    @get:Rule val compose = createComposeRule()

    private fun show(state: ConnectionTestUiState, onRun: () -> Unit = {}) {
        // The spinner is an indeterminate animation: freeze the clock so the golden is stable.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            OneRingTheme(darkTheme = false) {
                CoreStatusContent(CoreStatusUiState.Content("ring-bridge 0.1.0", "Android 15 (API 35)"), onRetry = {}) {
                    ConnectionTestCard(state, onRun)
                }
            }
        }
        compose.mainClock.advanceTimeBy(FRAME_MS)
    }

    @Test
    fun idleRunsTheTestOnTap() {
        var runs = 0
        show(ConnectionTestUiState.Idle) { runs++ }

        compose.onNodeWithText("It changes nothing on the ring", substring = true).assertIsDisplayed()
        compose.onNode(hasClickAction()).assertIsEnabled().performClick()

        assertEquals(1, runs)
    }

    @Test
    fun runningDisablesTheButton() {
        show(ConnectionTestUiState.Running)

        compose.onNode(hasClickAction()).assertIsNotEnabled()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun anErrorShowsWhatToDo() {
        show(
            ConnectionTestUiState.Done(
                "No ring found: put it on its charger next to the phone".asUiText(),
                isError = true,
            ),
        )

        compose.onNodeWithText("No ring found: put it on its charger next to the phone").assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun anExpectedAnswerIsShownCalmly() {
        val message = "The ring answered and asked for a bond: expected, because this phone isn't paired with it"
        show(ConnectionTestUiState.Done(message.asUiText(), isError = false))

        compose.onNodeWithText(message).assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    private companion object {
        const val FRAME_MS = 16L
    }
}
