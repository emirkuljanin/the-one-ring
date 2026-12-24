package emirkuljanin.one.ring.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.components.NO_NIGHTS_YET
import emirkuljanin.one.ring.ui.components.Score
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

/** UI behaviour and screenshots of the Today screen, from [TodayPreviewData]. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class TodayScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun show(state: TodayUiState, onRetry: () -> Unit = {}) = compose.setContent {
        TestPage { TodayContent(state = state, isDemo = true, onRetry = onRetry) }
    }

    @Test
    fun contentShowsTheLastNightCard() {
        show(TodayPreviewData.content)
        // Every card names its night.
        compose.onAllNodesWithText("Last night").assertCountEquals(5)
        compose.onNodeWithText("6 h 20 min").assertIsDisplayed()
        compose.onNodeWithText("Demo data").assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun anEstimatedNightSaysSo() {
        show(TodayPreviewData.estimatedNight)
        compose.onNodeWithText("Estimated").assertIsDisplayed()
        compose.onNodeWithContentDescription("Last night", substring = true)
            .assertContentDescriptionContains("Estimated", substring = true)
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun rechargeShowsWhatMovedIt() {
        show(TodayPreviewData.content)
        compose.onNodeWithText("71").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("What moved it").performScrollTo().assertIsDisplayed()
        // One row is one thing for a screen reader.
        compose.onNode(hasText("Resting HR") and hasText("56 bpm, +4 bpm vs usual") and hasText("−8")).assertExists()
    }

    @Test
    fun motionShowsBelowTheActivityOfToday() {
        show(TodayPreviewData.content)
        compose.onNodeWithText("The Activity tab says what moved it").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Motion").assertIsDisplayed()
        compose.onNodeWithText("Yesterday").assertIsDisplayed()
        compose.onNodeWithText("81").assertIsDisplayed()
    }

    @Test
    fun rechargeWithFewNightsAndWithoutAScore() {
        compose.setContent {
            TestPage(dark = true) {
                Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
                    Score(TodayPreviewData.firstScore)
                    Score(TodayPreviewData.noScore)
                }
            }
        }
        compose.onNodeWithText("Not enough nights yet (3/5)").assertIsDisplayed()
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun activityShowsBeforeTheFirstNight() {
        show(TodayPreviewData.activityBeforeTheFirstNight)
        compose.onNodeWithText(NO_NIGHTS_YET.english()).assertIsDisplayed()
        compose.onNodeWithText("5,200").assertIsDisplayed()
        compose.onNodeWithText("Estimated", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Motion").assertIsDisplayed()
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
