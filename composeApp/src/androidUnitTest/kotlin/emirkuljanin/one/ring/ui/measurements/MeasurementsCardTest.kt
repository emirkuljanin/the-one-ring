package emirkuljanin.one.ring.ui.measurements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.measurements.MeasurementsUiState.Shown
import emirkuljanin.one.ring.ui.measurements.MeasurementsUiState.Status
import emirkuljanin.one.ring.ui.testing.TestPage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class MeasurementsCardTest {
    @get:Rule val compose = createComposeRule()

    private val off = Shown("…1234", Status.Off("daytime heart rate and SpO2"))
    private var enabled = 0

    private fun show(vararg states: MeasurementsUiState, dark: Boolean = false) {
        compose.setContent {
            TestPage(dark = dark) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    states.forEach { state -> MeasurementsCard(state, onEnable = { enabled++ }) }
                }
            }
        }
    }

    private fun tap(text: String, inDialog: Boolean = false) {
        val node = if (inDialog) {
            compose.onNode(hasText(text) and hasAnyAncestor(isDialog()))
        } else {
            compose.onNodeWithText(text)
        }
        node.performClick()
    }

    private fun showEveryState(dark: Boolean) {
        compose.mainClock.autoAdvance = false // the spinner never stops
        show(
            off.copy(status = Status.Unknown),
            off,
            off.copy(isEnabling = true),
            off.copy(
                status = Status.Off("SpO2"),
                problem = "The ring didn't switch on SpO2: put it on its charger and try again",
            ),
            off.copy(status = Status.On(enabledOn = null)),
            off.copy(status = Status.On(enabledOn = "Wed 23 Dec")),
            off.copy(status = Status.On(enabledOn = null, triedOn = "Wed 23 Dec")),
            dark = dark,
        )
        compose.mainClock.advanceTimeBy(FRAME_MS)
    }

    @Test
    fun everyStateInLight() {
        showEveryState(dark = false)
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun everyStateInDark() {
        showEveryState(dark = true)
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun enableAsksFirstAndCancelChangesNothing() {
        show(off)

        tap("Enable")
        compose.onNodeWithText("ring …1234", substring = true).assertIsDisplayed()
        compose.onNode(isDialog()).captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
        tap("Cancel", inDialog = true)
        compose.onNode(isDialog()).assertDoesNotExist()
        assertEquals(0, enabled)

        tap("Enable")
        assertEquals(0, enabled)
        tap("Enable", inDialog = true)
        compose.onNode(isDialog()).assertDoesNotExist()
        assertEquals(1, enabled)
    }

    @Test
    fun tryingAgainAsksAgain() {
        show(off.copy(problem = "The link dropped"), dark = true)

        tap("Try again")

        compose.onNode(isDialog()).captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
        assertEquals(0, enabled)
    }

    private companion object {
        const val FRAME_MS = 16L
    }
}
