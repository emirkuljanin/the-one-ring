package emirkuljanin.one.ring.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import emirkuljanin.one.ring.ui.heart.live.LiveHeartRateCard
import emirkuljanin.one.ring.ui.heart.live.LiveHeartRateUiState
import emirkuljanin.one.ring.ui.measurements.MeasurementsCard
import emirkuljanin.one.ring.ui.measurements.MeasurementsUiState.Shown
import emirkuljanin.one.ring.ui.measurements.MeasurementsUiState.Status
import emirkuljanin.one.ring.ui.measurements.StepDataCard
import emirkuljanin.one.ring.ui.measurements.StepDataUiState
import emirkuljanin.one.ring.ui.testing.TestPage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import emirkuljanin.one.ring.ui.text.asUiText
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertTrue

/**
 * The questions before a tier 2 ring command, on a small iPhone's screen in landscape, in Norwegian and with larger
 * text: all of the text can be read, and both answers are in sight.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = "nb-rNO-w667dp-h375dp-land-xhdpi")
class DialogTextTest {
    @get:Rule val compose = createComposeRule()

    /** The phone's own setting: a dialog doesn't take over the density that a test page provides. */
    @Before
    fun largerText() = RuntimeEnvironment.setFontScale(1.5f)

    @Test
    fun theWholeQuestionBeforeALiveMeasurementCanBeRead() = assertCanBeRead("Mål nå", "Mål") {
        LiveHeartRateCard(LiveHeartRateUiState.Ready("…1234"), onMeasure = {}, onStop = {})
    }

    @Test
    fun theWholeQuestionBeforeTurningMeasurementsOffCanBeRead() = assertCanBeRead("Slå av", "Slå av") {
        val on = Status.Known(on = "puls på dagtid og oksygen i blodet".asUiText(), off = null)
        MeasurementsCard(Shown("…1234", on), onSwitch = {})
    }

    @Test
    fun theWholeQuestionBeforeEnablingStepDataCanBeRead() = assertCanBeRead("Slå på", "Slå på") {
        StepDataCard(StepDataUiState.Shown("…1234", StepDataUiState.Status.Off), onSwitch = {})
    }

    private fun assertCanBeRead(button: String, confirm: String, card: @Composable () -> Unit) {
        compose.setContent { TestPage { card() } }
        compose.onNode(hasText(button) and hasClickAction()).performClick()

        val inDialog = hasAnyAncestor(isDialog())
        val confirmButton = compose.onNode(hasText(confirm) and hasClickAction() and inDialog).assertIsDisplayed()
        compose.onNode(hasText("Avbryt") and inDialog).assertIsDisplayed()
        compose.onNode(hasScrollAction() and inDialog)
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        compose.waitForIdle()
        val text = compose.onNode(hasText("Dette endrer en innstilling", substring = true) and inDialog)
            .fetchSemanticsNode()
        val end = text.positionInRoot.y + text.size.height
        val buttonTop = confirmButton.fetchSemanticsNode().positionInRoot.y
        assertTrue(end <= buttonTop, "the text ends at $end px, behind the button at $buttonTop px")
    }
}
