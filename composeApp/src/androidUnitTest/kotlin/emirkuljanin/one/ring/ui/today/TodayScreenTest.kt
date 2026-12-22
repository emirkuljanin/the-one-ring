package emirkuljanin.one.ring.ui.today

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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

/** UI behaviour and screenshots of the Today screen, from [TodayPreviewData]. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class TodayScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun show(state: TodayUiState, onRetry: () -> Unit = {}) = compose.setContent {
        OneRingTheme(darkTheme = false) { TodayContent(state = state, isDemo = true, onRetry = onRetry) }
    }

    @Test
    fun contentShowsTheLastNightCard() {
        show(TodayPreviewData.content)
        // The sleep card and the heart card both name the night.
        compose.onAllNodesWithText("Last night").assertCountEquals(2)
        compose.onNodeWithText("7 h 12 min").assertIsDisplayed()
        compose.onNodeWithText("Demo data").assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun emptyExplainsWhy() {
        show(TodayPreviewData.empty)
        compose.onNodeWithText("Not paired yet: pair your ring on the Device tab").assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun errorShowsTheReasonAndRetryCallsBack() {
        var retries = 0
        show(TodayPreviewData.error) { retries++ }
        compose.onNodeWithText("couldn't decode the summary", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Retry").performClick()
        assertEquals(1, retries)
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }
}
