package emirkuljanin.one.ring.ui.measurements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.measurements.MeasurementsUiState.Shown
import emirkuljanin.one.ring.ui.measurements.MeasurementsUiState.Status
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
class MeasurementsCardTest {
    @get:Rule val compose = createComposeRule()

    private val both = "daytime heart rate and blood oxygen"
    private val off = Shown("…1234", Status.Known(on = null, off = both.asUiText(), showsResetHint = true))
    private val on = off.copy(status = Status.Known(on = both.asUiText(), off = null))
    private val partly = off.copy(
        status = Status.Known(on = "daytime heart rate".asUiText(), off = "blood oxygen".asUiText()),
    )
    private val switched = mutableListOf<Boolean>()

    private fun show(vararg states: MeasurementsUiState, dark: Boolean = false) {
        compose.setContent {
            TestPage(dark = dark) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    states.forEach { state -> MeasurementsCard(state, onSwitch = { switched += it }) }
                }
            }
        }
    }

    private fun showEveryState(dark: Boolean) {
        compose.mainClock.autoAdvance = false // the spinner never stops
        show(
            off.copy(status = Status.NotAsked),
            off.copy(status = Status.NoAnswer),
            off,
            off.copy(
                status = Status.Known(
                    null,
                    both.asUiText(),
                    "Last tried to turn them off from this phone on Wed 23 Dec.".asUiText(),
                ),
                isSwitching = true,
            ),
            partly.copy(
                problem = "The ring didn't start measuring blood oxygen: put it on its charger and try again"
                    .asUiText(),
            ),
            on.copy(
                status = Status.Known(both.asUiText(), null, "Last enabled from this phone on Wed 23 Dec.".asUiText()),
            ),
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

    /** The dialog names both, even when the last sync found only one off: the ring may have changed since. */
    private fun asksFirst(state: Shown, button: String, expected: Boolean, dark: Boolean) {
        fun tap(text: String, inDialog: Boolean = false) {
            val place = if (inDialog) hasAnyAncestor(isDialog()) else hasAnyAncestor(isDialog()).not()
            compose.onNode(hasText(text) and place).performClick()
        }
        show(state, dark = dark)

        tap(button)
        compose.onNodeWithText("ring …1234", substring = true).assertIsDisplayed()
        compose.onNode(hasText(both, substring = true) and hasAnyAncestor(isDialog())).assertIsDisplayed()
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
    fun enableAsksFirstAndCancelChangesNothing() = asksFirst(partly, "Enable", expected = true, dark = false)

    @Test
    fun turnOffAsksFirstAndCancelChangesNothing() = asksFirst(partly, "Turn off", expected = false, dark = true)

    /** A ring that was paired again: the record of the last switch is from before its reset. */
    @Test
    fun allOffSaysWhyAndOffersOnlyEnabling() {
        val lastSwitch = "Last enabled from this phone on Wed 23 Dec."
        show(off.copy(status = Status.Known(null, both.asUiText(), lastSwitch.asUiText(), showsResetHint = true)))
        compose.onNodeWithText(
            "Not measuring by itself: $both. A ring starts like this after a reset. $lastSwitch",
        ).assertIsDisplayed()
        compose.onNodeWithText("Enable").assertIsDisplayed()
        compose.onNodeWithText("Turn off").assertDoesNotExist()
    }

    @Test
    fun allOnOffersOnlyTurningOff() {
        show(on)
        compose.onNodeWithText("Turn off").assertIsDisplayed()
        compose.onNodeWithText("Enable").assertDoesNotExist()
    }

    @Test
    fun aLiveMeasurementThatWasCutOffIsExplained() {
        val cutOff = Status.Known("blood oxygen".asUiText(), "daytime heart rate".asUiText(), showsLeftLive = true)
        show(off.copy(status = cutOff), off.copy(status = Status.Known(null, both.asUiText(), showsLeftLive = true)))
        for (text in listOf("still set to a live measurement that was cut off", "Enable")) {
            compose.onAllNodesWithText(text, substring = true).assertCountEquals(2)
        }
        compose.onNodeWithText("Measurements partly on").assertIsDisplayed()
        compose.onNodeWithText("Measurements").assertIsDisplayed() // not "off": it measures
    }

    private companion object {
        const val FRAME_MS = 16L
    }
}
