package emirkuljanin.one.ring.ui.heart.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.testing.TestPage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import emirkuljanin.one.ring.ui.theme.LocalReduceMotion
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The card's states, from [LiveHeartRatePreviewData]: its clock stands still, so every picture is the same. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class LiveHeartRateCardTest {
    @get:Rule val compose = createComposeRule()

    private var measured = 0
    private var stopped = 0

    private fun show(
        vararg states: LiveHeartRateUiState,
        dark: Boolean = false,
        fontScale: Float = 1f,
        reduceMotion: Boolean = false,
    ) = compose.setContent {
        CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
            TestPage(dark = dark, fontScale = fontScale) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    states.forEach { LiveHeartRateCard(it, onMeasure = { measured++ }, onStop = { stopped++ }) }
                }
            }
        }
    }

    private fun capture() = compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)

    @Test
    fun measuringAndResultInLight() {
        show(LiveHeartRatePreviewData.measuring, LiveHeartRatePreviewData.result)
        compose.onNodeWithText("22 s left").assertIsDisplayed()
        compose.onNodeWithContentDescription("Heart rate now: ", substring = true).assertExists()
        compose.onNodeWithContentDescription("Average heart rate: ", substring = true).assertExists()
        capture()
    }

    @Test
    fun measuringAndResultInDark() {
        show(LiveHeartRatePreviewData.measuring, LiveHeartRatePreviewData.result, dark = true)
        capture()
    }

    @Test
    fun beforeTheFirstBeats() {
        show(LiveHeartRatePreviewData.ready, LiveHeartRateUiState.Connecting, LiveHeartRatePreviewData.searching)
        compose.onNodeWithText("Finding your pulse: keep your hand still").assertExists()
        capture()
    }

    @Test
    fun problemsAreExplained() {
        show(LiveHeartRatePreviewData.tooFew, LiveHeartRatePreviewData.notPutBack)
        capture()
    }

    @Test
    fun theLargestTextStaysInsideTheCircle() {
        show(LiveHeartRatePreviewData.result, fontScale = 2f)
        capture()
    }

    @Test
    fun withoutMotionTheNumberIsEnough() {
        compose.mainClock.autoAdvance = false // its ticks never stop
        show(LiveHeartRatePreviewData.measuring, LiveHeartRatePreviewData.result, reduceMotion = true)
        compose.mainClock.advanceTimeByFrame()
        capture()
    }

    @Test
    fun measuringAsksFirst() {
        show(LiveHeartRatePreviewData.ready, LiveHeartRatePreviewData.result)
        for (start in listOf("Measure now", "Measure again")) {
            measured = 0
            compose.onNodeWithText(start).performClick()
            compose.onNodeWithText("This changes a setting on ring …1234", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Cancel").performClick()
            compose.onNode(isDialog()).assertDoesNotExist()
            assertEquals(0, measured)

            compose.onNodeWithText(start).performClick()
            compose.onNode(hasText("Measure") and hasAnyAncestor(isDialog())).performClick()
            compose.onNode(isDialog()).assertDoesNotExist()
            assertEquals(1, measured)
        }
    }

    @Test
    fun itStopsOnce() {
        var state by mutableStateOf(LiveHeartRatePreviewData.measuring)
        compose.setContent { TestPage { LiveHeartRateCard(state, onMeasure = {}, onStop = { stopped++ }) } }
        compose.onNodeWithText("Stop").performClick()
        assertEquals(1, stopped)

        state = LiveHeartRatePreviewData.ending
        compose.onNodeWithText("Setting the ring back…").assertIsDisplayed()
        compose.onNodeWithText("Stop").assertIsNotEnabled()
    }
}
