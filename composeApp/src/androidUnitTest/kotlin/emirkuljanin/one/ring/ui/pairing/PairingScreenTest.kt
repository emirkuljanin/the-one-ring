package emirkuljanin.one.ring.ui.pairing

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.core.data.StoredKey
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.core.testing.FakeSecureScreen
import emirkuljanin.one.ring.ui.key.KeyBackupCard
import emirkuljanin.one.ring.ui.testing.TestPage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import emirkuljanin.one.ring.ui.text.asUiText
import emirkuljanin.one.ring.ui.text.englishText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The pairing steps, from the checklist to the key backup. Synthetic ring and key only. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class PairingScreenTest {
    @get:Rule val compose = createComposeRule()
    private val secureScreen = FakeSecureScreen()

    private fun show(state: PairingUiState, actions: PairingActions = PairingActions(), dark: Boolean = false) =
        compose.setContent {
            TestPage(dark = dark) {
                PairingContent(state, actions) {
                    KeyBackupCard({ FakeRingCore.SYNTHETIC_KEY }, secureScreen, onSaved = {})
                }
            }
        }

    private fun capture() = compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)

    @Test
    fun theChecklistBlocksUntilEverythingIsTicked() {
        val ticks = mutableListOf<PairingCheck>()
        show(
            PairingUiState.Checklist(ticked = setOf(PairingCheck.RingReset)),
            PairingActions(onTick = { check, _ -> ticks += check }),
        )

        compose.onNodeWithText("Find my ring").assertIsNotEnabled()
        compose.onNodeWithText(englishText(PairingCheck.OnCharger.label)).performClick()
        assertEquals(listOf(PairingCheck.OnCharger), ticks)
        compose.onNodeWithText("Bluetooth settings list the ring as paired", substring = true).assertIsDisplayed()
        capture()
    }

    @Test
    fun aProblemShowsUnderTheFinishedChecklistInTheDarkToo() {
        show(
            PairingUiState.Checklist(PairingCheck.entries.toSet(), problem = "Turn on Bluetooth".asUiText()),
            dark = true,
        )

        compose.onNodeWithText("Turn on Bluetooth").assertIsDisplayed()
        compose.onNodeWithText("Find my ring").assertIsEnabled()
        capture()
    }

    @Test
    fun theConfirmStepNamesTheRing() {
        var installs = 0
        show(PairingUiState.Confirm("…1234", StoredKey.None), PairingActions(onInstallKey = { installs++ }))

        compose.onNodeWithText("Install a new key on ring …1234?").assertIsDisplayed()
        capture()
        compose.onNodeWithText("Install the key").performClick()
        assertEquals(1, installs)
    }

    @Test
    fun aFailureAfterTheKeyWasSavedOffersASync() {
        show(PairingUiState.Failed("The link dropped. The key is saved on this phone.".asUiText(), canTrySync = true))

        compose.onNodeWithText("Try a sync").assertIsEnabled()
        compose.onNodeWithText("Try again").assertIsEnabled()
        capture()
    }

    @Test
    fun theKeyBackupIsProtectedAndCopies() {
        show(PairingUiState.BackUpKey)

        compose.onNodeWithText("0123 4567 89ab cdef\n0123 4567 89ab cdef").assertIsDisplayed()
        assertTrue("screenshots are blocked while the key is visible", secureScreen.isSecure)
        capture()

        compose.onNodeWithText("Copy").performClick()
        compose.onNodeWithText("Copied", substring = true).assertIsDisplayed()
        assertEquals(1, secureScreen.copies)
    }

    @Test
    fun aKeyThatCannotBeReadNowCanBeTriedAgainOrLater() {
        val taps = mutableListOf<String>()
        show(
            PairingUiState.KeyNotShown("The storage didn't respond".asUiText(), canRetry = true),
            PairingActions(onRetry = { taps += "again" }, onClose = { taps += "later" }),
        )

        compose.onNodeWithText("The app couldn't check your ring's key.").assertIsDisplayed()
        capture()
        compose.onNodeWithText("Try again").performClick()
        compose.onNodeWithText("Later").performClick()
        assertEquals(listOf("again", "later"), taps)
    }

    @Test
    fun aLostKeyCanBeImportedOrARingPaired() {
        val taps = mutableListOf<String>()
        show(
            PairingUiState.KeyNotShown("The key is gone".asUiText(), canRetry = false),
            PairingActions(onRetry = { taps += "pair" }, onImportKey = { taps += "import" }),
        )

        compose.onNodeWithText("The app couldn't check your ring's key.").assertDoesNotExist()
        capture()
        compose.onNodeWithText("Import a key").performClick()
        compose.onNodeWithText("Pair a ring").performClick()
        assertEquals(listOf("import", "pair"), taps)
    }

    @Test
    fun demoDataSaysHowToContinue() {
        var turnedOff = 0
        show(PairingUiState.DemoData(), PairingActions(onTurnOffDemo = { turnedOff++ }))

        compose.onNodeWithText("Turn off demo data").performClick()
        assertEquals(1, turnedOff)
    }
}
