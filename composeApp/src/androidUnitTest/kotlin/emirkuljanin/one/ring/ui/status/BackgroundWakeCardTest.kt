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

/** The Diagnostics card that only an iPhone shows. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class BackgroundWakeCardTest {
    @get:Rule val compose = createComposeRule()

    private fun show(vararg states: BackgroundWakeUiState) = compose.setContent {
        OneRingTheme(darkTheme = false) {
            CoreStatusContent(CoreStatusPreviewData.content, onRetry = {}) { states.forEach { BackgroundWakeCard(it) } }
        }
    }

    @Test
    fun saysWhetherIosStartsTheSyncs() {
        show(
            BackgroundWakeUiState.Content(
                setting = "Background App Refresh is on".asUiText(),
                isBlocked = false,
                request = listOf("Last asked iOS".asUiText(), "iOS accepted".asUiText()),
                lastRun = "iOS last started one".asUiText(),
            ),
            BackgroundWakeUiState.Content(
                setting = "Low Power Mode is on".asUiText(),
                isBlocked = true,
                request = listOf("Not asked yet".asUiText()),
                lastRun = "iOS hasn't started one yet".asUiText(),
            ),
        )

        compose.onNodeWithText("iOS last started one").assertIsDisplayed()
        compose.onNodeWithText("Low Power Mode is on").assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun anAndroidPhoneShowsNothing() {
        show(BackgroundWakeUiState.Hidden)

        compose.onNodeWithText("Background sync on this iPhone").assertDoesNotExist()
    }
}
