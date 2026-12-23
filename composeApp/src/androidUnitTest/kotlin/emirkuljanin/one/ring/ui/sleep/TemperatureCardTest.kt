package emirkuljanin.one.ring.ui.sleep

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.testing.TestPage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val CARD = "card"

/** The skin temperature card alone, from [SleepPreviewData]. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class TemperatureCardTest {
    @get:Rule val compose = createComposeRule()

    private fun show(state: SleepUiState, dark: Boolean = false, fontScale: Float = 1f) {
        val temperature = (state as SleepUiState.Content).temperature
        compose.setContent { TestPage(Modifier.testTag(CARD), dark, fontScale) { TemperatureCard(temperature) } }
    }

    private fun capture() =
        compose.onNodeWithTag(CARD).captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)

    @Test
    fun showsTheDifferenceAndNeverTheTemperature() {
        show(SleepPreviewData.content)
        compose.onNodeWithContentDescription("Skin temperature in the last 30 nights", substring = true)
            .assertIsDisplayed()
        compose.onNodeWithText("Last night · vs usual").assertIsDisplayed()
        compose.onNodeWithText("Your usual range").assertIsDisplayed()
        compose.onNodeWithText("34", substring = true).assertDoesNotExist()
        capture()
    }

    @Test
    fun darkKeepsTheRangeVisible() {
        show(SleepPreviewData.content, dark = true)
        capture()
    }

    @Test
    fun theLargestTextStillFits() {
        show(SleepPreviewData.content, fontScale = 2f)
        capture()
    }

    @Test
    fun anOlderPickedNightIsMarked() {
        show(SleepPreviewData.olderPicked)
        compose.onNodeWithText("Night to Tue 15 Dec · vs usual").assertIsDisplayed()
        capture()
    }

    @Test
    fun oldDataSaysThereIsNothingToDraw() {
        show(SleepPreviewData.old)
        compose.onNodeWithText("No values in the last 30 nights").assertIsDisplayed()
        capture()
    }
}
