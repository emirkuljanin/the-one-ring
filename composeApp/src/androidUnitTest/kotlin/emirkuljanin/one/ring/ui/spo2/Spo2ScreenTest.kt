package emirkuljanin.one.ring.ui.spo2

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.testing.TestPage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import emirkuljanin.one.ring.ui.text.english
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** UI behaviour and screenshots of the blood oxygen screen, from [Spo2PreviewData]. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class Spo2ScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun show(state: Spo2UiState, dark: Boolean = false, fontScale: Float = 1f, onRetry: () -> Unit = {}) =
        compose.setContent {
            TestPage(dark = dark, fontScale = fontScale) {
                Spo2Content(state, isDemo = true, onRetry = onRetry)
            }
        }

    private fun capture() = compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)

    @Test
    fun contentShowsTheCurveAndTheTrend() {
        show(Spo2PreviewData.content)
        compose.onNodeWithText("Demo data").assertIsDisplayed()
        // Once, for people who know the term.
        compose.onNodeWithText("SpO2", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Blood oxygen from 23:16 to 06:52", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Blood oxygen in the last 30 nights", substring = true)
            .performScrollTo().assertIsDisplayed()
        capture()
    }

    @Test
    fun darkKeepsTheCurveVisible() {
        show(Spo2PreviewData.content, dark = true)
        capture()
    }

    @Test
    fun theLargestTextStillFits() {
        show(Spo2PreviewData.content, fontScale = 2f)
        capture()
    }

    @Test
    fun notMeasuredLatelyExplainsItselfAndKeepsOlderNights() {
        show(Spo2PreviewData.off)
        compose.onNodeWithText(NOT_MEASURED_LATELY.english()).assertIsDisplayed()
        compose.onNodeWithContentDescription("Blood oxygen in the last 30 nights", substring = true).assertIsDisplayed()
        capture()
    }

    @Test
    fun switchedOffPointsToTheDeviceTab() {
        show(Spo2PreviewData.switchedOff, dark = true)
        compose.onNodeWithText(SWITCHED_OFF.english()).assertIsDisplayed()
        capture()
    }

    @Test
    fun neverMeasuredHasNoEmptyCharts() {
        show(Spo2PreviewData.neverMeasured)
        compose.onNodeWithText(NOT_MEASURED_LATELY.english()).assertIsDisplayed()
        compose.onNodeWithText("No values in the last 30 nights").assertIsDisplayed()
    }

    @Test
    fun emptyExplainsWhy() {
        show(Spo2PreviewData.empty)
        compose.onNodeWithText("Not paired yet: pair your ring on the Device tab").assertIsDisplayed()
        capture()
    }

    @Test
    fun errorShowsTheReasonAndRetryCallsBack() {
        var retries = 0
        show(Spo2PreviewData.error) { retries++ }
        compose.onNodeWithText("Retry").performClick()
        assertEquals(1, retries)
        capture()
    }
}
