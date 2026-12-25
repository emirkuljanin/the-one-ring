package emirkuljanin.one.ring.ui.measurements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import emirkuljanin.one.ring.ui.measurements.StepDataUiState.Shown
import emirkuljanin.one.ring.ui.measurements.StepDataUiState.Status
import emirkuljanin.one.ring.ui.testing.TestPage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import emirkuljanin.one.ring.ui.text.asUiText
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
class StepDataCardTest {
    @get:Rule val compose = createComposeRule()

    private val off = Shown("…1234", Status.Off)
    private val on = Shown("…1234", Status.On, "Last enabled from this phone on Fri 25 Dec.".asUiText())
    private val switched = mutableListOf<Boolean>()

    private fun showEveryState(dark: Boolean) {
        compose.mainClock.autoAdvance = false // the spinner never stops
        val states = listOf(
            Shown("…1234", Status.NotAsked),
            Shown("…1234", Status.NoAnswer),
            off,
            off.copy(isSwitching = true),
            off.copy(
                lastSwitch = "Last tried to enable it from this phone on Fri 25 Dec.".asUiText(),
                problem = "The link dropped: put the ring on its charger and try again".asUiText(),
            ),
            on,
        )
        compose.setContent {
            TestPage(dark = dark) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    states.forEach { state -> StepDataCard(state, onSwitch = { switched += it }) }
                }
            }
        }
        compose.mainClock.advanceTimeBy(FRAME_MS)
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun everyStateInLight() = showEveryState(dark = false)

    @Test
    fun everyStateInDark() = showEveryState(dark = true)

    private fun tap(text: String, inDialog: Boolean = false) {
        val place = if (inDialog) hasAnyAncestor(isDialog()) else hasAnyAncestor(isDialog()).not()
        compose.onNode(hasText(text) and place).performClick()
    }

    private fun asksFirst(state: Shown, button: String, other: String, expected: Boolean) {
        compose.setContent { TestPage { StepDataCard(state, onSwitch = { switched += it }) } }
        compose.onNodeWithText(other).assertDoesNotExist()

        tap(button)
        compose.onNodeWithText("ring …1234", substring = true).assertIsDisplayed()
        compose.onNode(isDialog()).captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
        tap("Cancel", inDialog = true)
        compose.onNode(isDialog()).assertDoesNotExist()

        tap(button)
        assertEquals(emptyList<Boolean>(), switched)
        tap(button, inDialog = true)
        compose.onNode(isDialog()).assertDoesNotExist()
        assertEquals(listOf(expected), switched)
    }

    @Test
    fun enableAsksFirstAndCancelChangesNothing() = asksFirst(off, "Enable", other = "Turn off", expected = true)

    @Test
    fun turnOffAsksFirstAndCancelChangesNothing() = asksFirst(on, "Turn off", other = "Enable", expected = false)

    /** A sync that ends while the question is open turns the button around, but not the question. */
    @Test
    fun aConfirmedQuestionDoesWhatItSaid() {
        var state by mutableStateOf(off)
        compose.setContent { TestPage { StepDataCard(state, onSwitch = { switched += it }) } }
        tap("Enable")
        state = on
        compose.onNodeWithText("Enable step data?").assertIsDisplayed()
        tap("Enable", inDialog = true)
        assertEquals(listOf(true), switched)
    }

    private companion object {
        const val FRAME_MS = 16L
    }
}
