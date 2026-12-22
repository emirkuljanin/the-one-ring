package emirkuljanin.one.ring.ui.sleep

import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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

/** UI behaviour and screenshots of the Sleep screen, from [SleepPreviewData]. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class SleepScreenTest {
    @get:Rule val compose = createComposeRule()

    private val selected = mutableListOf<LocalDate>()

    private fun show(state: SleepUiState, dark: Boolean = false, fontScale: Float = 1f, onRetry: () -> Unit = {}) =
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                OneRingTheme(darkTheme = dark) {
                    Surface { SleepContent(state, isDemo = true, onSelect = { selected += it }, onRetry = onRetry) }
                }
            }
        }

    private fun capture() = compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)

    @Test
    fun contentShowsTheNightAndTheTrend() {
        show(SleepPreviewData.content)
        compose.onNodeWithText("7 h 12 min").assertIsDisplayed()
        compose.onNodeWithText("Demo data").assertIsDisplayed()
        compose.onNodeWithContentDescription("Sleep stages from 23:20 to 06:52", substring = true).assertIsDisplayed()
        capture()
    }

    @Test
    fun darkKeepsTheStagesApart() {
        show(SleepPreviewData.content, dark = true)
        capture()
    }

    @Test
    fun theLargestTextStillFits() {
        show(SleepPreviewData.content, fontScale = 2f)
        capture()
        compose.onNodeWithContentDescription("Time asleep", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun anIncompleteNightSaysSo() {
        show(SleepPreviewData.incomplete)
        compose.onNodeWithText("Parts of this night have no sleep stage").assertIsDisplayed()
        capture()
    }

    @Test
    fun arrowsAndTheListPickANight() {
        show(SleepPreviewData.content)
        val next = hasContentDescription("Next night") and hasClickAction()
        compose.onNode(next).assertIsNotEnabled()
        compose.onNode(hasContentDescription("Previous night") and hasClickAction()).assertIsEnabled().performClick()

        compose.onNodeWithText("Last night").performClick()
        compose.onNodeWithText("Night to Mon 14 Dec").performClick()

        assertEquals(listOf(LocalDate(2026, 12, 17), LocalDate(2026, 12, 14)), selected)
    }

    @Test
    fun theNightTitleSaysItOpensAList() {
        show(SleepPreviewData.content)
        val action = compose.onNodeWithText("Last night").fetchSemanticsNode().config[SemanticsActions.OnClick]
        assertEquals("Choose a night", action.label)
        // The whole spoken text: the arrow glyph stays silent.
        compose.onNodeWithText("Last night").assertTextEquals("Last night")
    }

    @Test
    fun emptyExplainsWhy() {
        show(SleepPreviewData.empty)
        compose.onNodeWithText("Not paired yet: pair your ring on the Device tab").assertIsDisplayed()
        capture()
    }

    @Test
    fun errorShowsTheReasonAndRetryCallsBack() {
        var retries = 0
        show(SleepPreviewData.error) { retries++ }
        compose.onNodeWithText("couldn't decode the summary").assertIsDisplayed()
        compose.onNodeWithText("Retry").performClick()
        assertEquals(1, retries)
        capture()
    }
}
