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

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class AsleepSignalCardTest {
    @get:Rule val compose = createComposeRule()

    private fun show(state: AsleepSignalUiState) = compose.setContent {
        OneRingTheme(darkTheme = false) {
            CoreStatusContent(CoreStatusPreviewData.content, onRetry = {}) { AsleepSignalCard(state) }
        }
    }

    private fun row(name: String, details: String) = AsleepSignalUiState.Row(name.asUiText(), details.asUiText())

    @Test
    fun everyValueShowsHowOftenItCame() {
        show(
            AsleepSignalUiState.Content(
                listOf(
                    row("Awake (0)", "Readings: 5,200 · 63 bpm · movement 6.8"),
                    row("Asleep (1)", "Readings: 42,600 · 52 bpm · movement 0.6"),
                    row("Meaning unknown (2)", "Never sent"),
                ),
            ),
        )

        compose.onNodeWithText("The ring's asleep signal").assertIsDisplayed()
        compose.onNodeWithText("Never sent").assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun aFailureSaysSo() {
        show(AsleepSignalUiState.Unreadable)

        compose.onNodeWithText("Couldn't read the readings").assertIsDisplayed()
    }

    @Test
    fun withoutReadingsItSaysSo() {
        show(AsleepSignalUiState.Empty)

        compose.onNodeWithText("No readings yet").assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }
}
