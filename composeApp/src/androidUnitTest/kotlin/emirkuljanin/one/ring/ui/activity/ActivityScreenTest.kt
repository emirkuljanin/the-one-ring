package emirkuljanin.one.ring.ui.activity

import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import emirkuljanin.one.ring.ui.theme.OneRingTheme
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** UI behaviour and screenshots of the Activity screen, from [ActivityPreviewData]. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class ActivityScreenTest {
    @get:Rule val compose = createComposeRule()

    private val selected = mutableListOf<LocalDate>()

    private fun show(state: ActivityUiState, dark: Boolean = false, fontScale: Float = 1f, onRetry: () -> Unit = {}) =
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                OneRingTheme(darkTheme = dark) {
                    Surface { ActivityContent(state, isDemo = true, onSelect = { selected += it }, onRetry = onRetry) }
                }
            }
        }

    private fun capture() = compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)

    @Test
    fun contentShowsTheDayAndTheTrend() {
        show(ActivityPreviewData.content)
        compose.onNodeWithText("5,200").assertIsDisplayed()
        compose.onNodeWithText("Demo data").assertIsDisplayed()
        compose.onNodeWithContentDescription("Movement by the hour", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Steps in the last 14 days", substring = true)
            .performScrollTo().assertIsDisplayed()
        capture()
    }

    @Test
    fun aFullDayShowsWhatMovedItsScore() {
        show(ActivityPreviewData.fullDay)
        compose.onNodeWithText("Motion").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("What moved it").performScrollTo().assertIsDisplayed()
        capture()
    }

    @Test
    fun darkKeepsTheBarsVisible() {
        show(ActivityPreviewData.content, dark = true)
        capture()
    }

    @Test
    fun theLargestTextStillFits() {
        show(ActivityPreviewData.content, fontScale = 2f)
        capture()
    }

    @Test
    fun nothingTodayKeepsTheOtherDays() {
        show(ActivityPreviewData.nothingToday)
        compose.onNodeWithText("No activity for today yet: sync your ring").assertIsDisplayed()
        compose.onNodeWithContentDescription("Steps in the last 14 days", substring = true).assertIsDisplayed()
        capture()
    }

    @Test
    fun arrowsAndBarsPickADay() {
        show(ActivityPreviewData.content)
        compose.onNode(hasContentDescription("Next day") and hasClickAction()).assertIsNotEnabled()
        compose.onNode(hasContentDescription("Previous day") and hasClickAction()).performClick()
        compose.onNodeWithContentDescription("Steps in the last 14 days", substring = true)
            .performScrollTo().performTouchInput { click(centerRight - Offset(5f, 0f)) }

        assertEquals(listOf(LocalDate(2026, 12, 17), LocalDate(2026, 12, 18)), selected)
    }

    @Test
    fun emptyExplainsWhy() {
        show(ActivityPreviewData.empty)
        compose.onNodeWithText("Not paired yet: pair your ring on the Device tab").assertIsDisplayed()
        capture()
    }

    @Test
    fun errorShowsTheReasonAndRetryCallsBack() {
        var retries = 0
        show(ActivityPreviewData.error) { retries++ }
        compose.onNodeWithText("couldn't decode the summary").assertIsDisplayed()
        compose.onNodeWithText("Retry").performClick()
        assertEquals(1, retries)
        capture()
    }
}
