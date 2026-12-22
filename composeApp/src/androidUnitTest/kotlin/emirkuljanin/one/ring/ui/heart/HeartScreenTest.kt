package emirkuljanin.one.ring.ui.heart

import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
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

/** UI behaviour and screenshots of the Heart screen, from [HeartPreviewData]. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class HeartScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun show(state: HeartUiState, dark: Boolean = false, fontScale: Float = 1f, onRetry: () -> Unit = {}) =
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                OneRingTheme(darkTheme = dark) {
                    Surface { HeartContent(state, isDemo = true, onRetry = onRetry) }
                }
            }
        }

    private fun capture() = compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)

    @Test
    fun contentShowsBothTrends() {
        show(HeartPreviewData.content)
        compose.onNodeWithText("Demo data").assertIsDisplayed()
        compose.onNodeWithContentDescription("Resting heart rate in the last 30 nights", substring = true)
            .assertIsDisplayed()
        capture()
    }

    @Test
    fun todayByTheHourIsBelow() {
        show(HeartPreviewData.content)
        compose.onNodeWithContentDescription("Heart rate today by the hour", substring = true)
            .performScrollTo().assertIsDisplayed()
        capture()
    }

    @Test
    fun darkKeepsTheBandVisible() {
        show(HeartPreviewData.content, dark = true)
        capture()
    }

    @Test
    fun theLargestTextStillFits() {
        show(HeartPreviewData.content, fontScale = 2f)
        capture()
    }

    @Test
    fun theFirstNightsExplainTheMissingRange() {
        show(HeartPreviewData.firstNights)
        assertEquals(
            2,
            compose.onAllNodesWithText("Not enough nights yet (2/5)", substring = true).fetchSemanticsNodes().size,
        )
        compose.onNodeWithText("Your usual range").assertDoesNotExist()
        compose.onNodeWithText("No heart rate for today yet: sync your ring").performScrollTo().assertIsDisplayed()
        capture()
    }

    @Test
    fun emptyExplainsWhy() {
        show(HeartPreviewData.empty)
        compose.onNodeWithText("Not paired yet: pair your ring on the Device tab").assertIsDisplayed()
        capture()
    }

    @Test
    fun errorShowsTheReasonAndRetryCallsBack() {
        var retries = 0
        show(HeartPreviewData.error) { retries++ }
        compose.onNodeWithText("Retry").performClick()
        assertEquals(1, retries)
        capture()
    }
}
