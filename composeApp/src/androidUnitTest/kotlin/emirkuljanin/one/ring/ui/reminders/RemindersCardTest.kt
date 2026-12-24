package emirkuljanin.one.ring.ui.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.core.domain.reminders.Reminder
import emirkuljanin.one.ring.ui.components.shortLabel
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.reminders_blocked
import emirkuljanin.one.ring.ui.resources.reminders_expiry
import emirkuljanin.one.ring.ui.testing.TestPage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import emirkuljanin.one.ring.ui.text.assertNothingIsEnglish
import emirkuljanin.one.ring.ui.text.isEnglish
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class RemindersCardTest {
    @get:Rule val compose = createComposeRule()

    private val off = RemindersUiState(isEnabled = true)
    private val expiry = uiText(Res.string.reminders_expiry, LocalDate(2026, 12, 24).shortLabel(), "13:05")
    private val blocked = uiText(Res.string.reminders_blocked)
    private val switched = mutableListOf<Boolean>()

    private fun show(vararg states: RemindersUiState, dark: Boolean = false) = compose.setContent {
        TestPage(dark = dark) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                states.forEach { state -> RemindersCard(state, onSwitch = { switched += it }) }
            }
        }
    }

    private fun capture(dark: Boolean) {
        show(
            off,
            off.copy(isOn = true),
            off.copy(problem = blocked),
            off.copy(isOn = true, expiry = expiry),
            off.copy(isOn = true, problem = blocked, expiry = expiry),
            RemindersUiState(),
            dark = dark,
        )
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }

    @Test
    fun everyStateInLight() = capture(dark = false)

    @Test
    fun everyStateInDark() = capture(dark = true)

    @Test
    @Config(qualifiers = "nb-rNO-" + UiTestSupport.PIXEL_7_PRO)
    fun everyStateInNorwegian() {
        capture(dark = false)
        compose.assertNothingIsEnglish()
    }

    @Test
    fun theWholeCardIsTheSwitch() {
        show(off)
        compose.onNode(isToggleable() and hasText("Reminders")).assertIsOff().performClick()
        assertEquals(listOf(true), switched)
    }

    @Test
    fun itWaitsWhileThePhoneAsks() {
        show(off.copy(isEnabled = false))
        compose.onNode(isToggleable()).assertIsNotEnabled()
    }

    /** A worker or a sync asks for them without any screen. */
    @Test
    fun theNotificationsHaveWords() = runTest {
        assertEquals("Time to sync your ring", reminderText(Reminder.SyncRing).title)
        assertEquals("Renew The One Ring", reminderText(Reminder.RenewApp).title)
    }

    @Test
    @Config(qualifiers = "nb-rNO")
    fun theNotificationsAreTranslated() = runTest {
        Reminder.entries.map { reminderText(it) }.forEach {
            assertFalse(it.title, isEnglish(it.title))
            assertFalse(it.body, isEnglish(it.body))
        }
        assertEquals("På tide å synkronisere ringen", reminderText(Reminder.SyncRing).title)
    }
}
