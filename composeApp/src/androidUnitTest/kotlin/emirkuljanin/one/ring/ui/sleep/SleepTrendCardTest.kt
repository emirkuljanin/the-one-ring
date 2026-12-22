package emirkuljanin.one.ring.ui.sleep

import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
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

/** The 14-night card on its own. [SleepScreenTest] has the screenshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class SleepTrendCardTest {
    @get:Rule val compose = createComposeRule()

    private val selected = mutableListOf<LocalDate>()

    private fun show(state: SleepUiState) = compose.setContent {
        OneRingTheme(darkTheme = false) {
            Surface(Modifier.testTag(CARD)) {
                TrendCard((state as SleepUiState.Content).trend, onSelect = {
                    selected +=
                        it
                })
            }
        }
    }

    @Test
    fun aPartlyStagedNightIsAnOutlineWithALegendEntry() {
        show(SleepPreviewData.incomplete)
        compose.onNodeWithText("Parts missing").assertIsDisplayed()
        // The card alone: in a full screen, one bar is smaller than the allowed difference.
        compose.onNodeWithTag(CARD).captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun completeNightsNeedNoExtraLegendEntry() {
        show(SleepPreviewData.content)
        compose.onNodeWithText("Parts missing").assertDoesNotExist()
    }

    @Test
    fun anEmptyTrendSaysWhy() {
        show(SleepPreviewData.old)
        compose.onNodeWithText("No nights with sleep stages in the last 14").assertIsDisplayed()
        compose.onNodeWithContentDescription("No nights", substring = true).assertDoesNotExist()
    }

    @Test
    fun tappingABarPicksItsNight() {
        show(SleepPreviewData.content)
        val chart = compose.onNodeWithContentDescription("Time asleep", substring = true)
        chart.performTouchInput { click(centerRight.copy(x = width - 10f)) }
        chart.performTouchInput { click(centerRight.copy(x = 1f)) } // the axis labels
        assertEquals(listOf(LocalDate(2026, 12, 18)), selected)
    }

    private companion object {
        const val CARD = "card"
    }
}
