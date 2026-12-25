package emirkuljanin.one.ring.ui.heart.live

import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import emirkuljanin.one.ring.ui.testing.TestPage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What the card does during a measurement. How it looks is in [LiveHeartRateCardTest]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class LiveHeartRateCardWhileMeasuringTest {
    @get:Rule val compose = createComposeRule()

    private var state by mutableStateOf(LiveHeartRatePreviewData.ready)
    private var stopped = 0
    private lateinit var view: View

    private fun show() = compose.setContent {
        view = LocalView.current
        TestPage { LiveHeartRateCard(state, onMeasure = {}, onStop = { stopped++ }) }
    }

    @Test
    fun itStopsOnce() {
        state = LiveHeartRatePreviewData.measuring
        show()
        compose.onNodeWithText("Stop").performClick()
        assertEquals(1, stopped)

        state = LiveHeartRatePreviewData.ending
        compose.onNodeWithText("Setting the ring back…").assertIsDisplayed()
        compose.onNodeWithText("Stop").assertIsNotEnabled()
    }

    /** A dark screen would end the measurement. */
    @Test
    fun theScreenStaysOnUntilTheRingIsBack() {
        show()
        val steps = listOf(
            LiveHeartRatePreviewData.ready to false,
            LiveHeartRateUiState.Connecting to true,
            LiveHeartRatePreviewData.measuring to true,
            LiveHeartRatePreviewData.ending to true,
            LiveHeartRatePreviewData.result to false,
        )
        for ((step, staysOn) in steps) {
            state = step
            compose.waitForIdle()
            assertEquals(step.toString(), staysOn, view.keepScreenOn)
        }
    }

    @Test
    fun aLostPulseIsNotShownAsNow() {
        state = LiveHeartRatePreviewData.lost
        show()
        compose.onNodeWithText("Finding your pulse: keep your hand still").assertIsDisplayed()
        compose.onNodeWithContentDescription("Heart rate now: ", substring = true).assertDoesNotExist()
    }
}
