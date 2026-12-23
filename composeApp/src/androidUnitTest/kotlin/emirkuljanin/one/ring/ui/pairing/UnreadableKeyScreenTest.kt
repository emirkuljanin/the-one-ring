package emirkuljanin.one.ring.ui.pairing

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.core.data.StoredKey
import emirkuljanin.one.ring.ui.testing.TestPage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The two steps before a key this phone can't read is replaced. Synthetic ring only. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class UnreadableKeyScreenTest {
    @get:Rule val compose = createComposeRule()

    private fun show(state: PairingUiState, actions: PairingActions, dark: Boolean = false) = compose.setContent {
        TestPage(dark = dark) { PairingContent(state, actions, keyCard = {}) }
    }

    private fun capture() = compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)

    /** Never "your backup": there may be none. */
    @Test
    fun anUnreadableKeyIsImportedOrReplaced() {
        val taps = mutableListOf<String>()
        show(
            PairingUiState.KeyUnreadable("…1234"),
            PairingActions(onImportKey = { taps += "import" }, onReplaceKey = { taps += "replace" }),
        )

        compose.onNodeWithText("open Pair ring again", substring = true).assertIsDisplayed()
        compose.onNodeWithText("official app can't reset", substring = true).assertIsDisplayed()
        compose.onNodeWithText("backup", substring = true, ignoreCase = true).assertDoesNotExist()
        capture()
        compose.onNodeWithText("Import a key").performClick()
        compose.onNodeWithText("Replace the key").performClick()
        assertEquals(listOf("import", "replace"), taps)
    }

    @Test
    fun replacingAKeyWarnsThatTheOldOneIsGoneForGood() {
        var installs = 0
        show(
            PairingUiState.Confirm("…1234", StoredKey.Unreadable),
            PairingActions(onInstallKey = { installs++ }),
            dark = true,
        )

        compose.onNodeWithText("for good", substring = true).assertIsDisplayed()
        capture()
        compose.onNodeWithText("Replace and install").performClick()
        assertEquals(1, installs)
    }
}
