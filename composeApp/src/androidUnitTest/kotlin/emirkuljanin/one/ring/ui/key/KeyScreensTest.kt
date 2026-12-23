package emirkuljanin.one.ring.ui.key

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.core.testing.FakeSecureScreen
import emirkuljanin.one.ring.ui.testing.TestPage
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Key backup and import screens. Synthetic key only. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class KeyScreensTest {
    @get:Rule val compose = createComposeRule()

    private fun capture() = compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)

    @Test
    fun theBackupAsksFirstAndUnprotectsTheScreenAfterwards() {
        val secureScreen = FakeSecureScreen()
        var state by mutableStateOf<KeyBackupUiState>(KeyBackupUiState.Ask())
        compose.setContent {
            TestPage {
                KeyBackupContent(state, onShow = { state = KeyBackupUiState.Showing }, onDone = {}) {
                    KeyBackupCard({ FakeRingCore.SYNTHETIC_KEY }, secureScreen) { state = KeyBackupUiState.Saved }
                }
            }
        }
        assertFalse(secureScreen.isSecure)
        capture()

        compose.onNodeWithText("Show the key").performClick()
        compose.runOnIdle { assertTrue(secureScreen.isSecure) }
        // The ring may have refused this key, and then an older one is still the right one.
        compose.onNodeWithText("Keep any older copy", substring = true).assertIsDisplayed()

        compose.onNodeWithText("I've saved it").performClick()
        compose.onNodeWithText("0123", substring = true).assertDoesNotExist()
        assertEquals("the copied key doesn't stay on the clipboard", 1, secureScreen.clearedCopies)
        compose.runOnIdle { assertFalse(secureScreen.isSecure) }
    }

    @Test
    fun darkKeepsTheKeyReadable() {
        compose.setContent {
            TestPage(dark = true) { KeyBackupCard({ FakeRingCore.SYNTHETIC_KEY }, FakeSecureScreen(), onSaved = {}) }
        }
        compose.onNodeWithText("0123", substring = true).assertExists()
        capture()
    }

    /** Nobody can confirm a backup of a key they don't see. */
    @Test
    fun aHiddenKeyCannotBeConfirmedAsSaved() {
        compose.setContent {
            TestPage { KeyBackupCard({ null }, FakeSecureScreen(), onSaved = {}) }
        }

        compose.onNodeWithText("The key is hidden").assertExists()
        compose.onNodeWithText("I've saved it").assertIsNotEnabled()
    }

    /** An iPhone can't block them, and its photos usually sync to the cloud. */
    @Test
    fun theCardWarnsAboutScreenshotsOnlyWhereTheyArePossible() {
        var secureScreen by mutableStateOf(FakeSecureScreen(blocksScreenshots = false))
        compose.setContent {
            TestPage {
                KeyBackupCard({ FakeRingCore.SYNTHETIC_KEY }, secureScreen, onSaved = {})
            }
        }
        compose.onNodeWithText("screenshot", substring = true).assertExists()
        capture()

        secureScreen = FakeSecureScreen(blocksScreenshots = true)
        compose.onNodeWithText("screenshot", substring = true).assertDoesNotExist()
    }

    /** The typed key is readable there too. */
    @Test
    fun theImportWarnsAboutScreenshotsOnlyWhereTheyArePossible() {
        var blocksScreenshots by mutableStateOf(false)
        compose.setContent {
            KeyImportContent(KeyImportUiState.Form(), blocksScreenshots, onImport = { _, _ -> }, onDone = {})
        }
        compose.onNodeWithText("screenshot", substring = true).assertExists()

        blocksScreenshots = true
        compose.onNodeWithText("screenshot", substring = true).assertDoesNotExist()
    }

    /** While one screen fades into the next, both are shown for a moment. */
    @Test
    fun theLeavingScreenDoesNotUnprotectTheNextOne() {
        val secureScreen = FakeSecureScreen()
        var first by mutableStateOf(true)
        var second by mutableStateOf(true)
        compose.setContent {
            if (first) ProtectScreen(secureScreen)
            if (second) ProtectScreen(secureScreen)
        }

        first = false
        compose.runOnIdle { assertTrue(secureScreen.isSecure) }
        second = false
        compose.runOnIdle { assertFalse(secureScreen.isSecure) }
    }

    @Test
    fun importPassesTheTypedKeyOnAndAsksBeforeReplacing() {
        val imports = mutableListOf<Pair<Boolean, Boolean>>()
        var state by mutableStateOf<KeyImportUiState>(KeyImportUiState.Form())
        compose.setContent {
            TestPage {
                KeyImportContent(
                    state,
                    blocksScreenshots = true,
                    onImport = { typed, replace ->
                        imports += (typed == FakeRingCore.SYNTHETIC_KEY) to replace
                        state = KeyImportUiState.Form(askReplace = true)
                    },
                    onDone = {},
                )
            }
        }
        compose.onNodeWithText("Import").assertIsNotEnabled()
        capture()

        compose.onNode(hasSetTextAction()).performTextInput(FakeRingCore.SYNTHETIC_KEY)
        compose.onNodeWithText("Import").performClick()
        compose.onNodeWithText("Replace the key").performClick()

        assertEquals(listOf(true to false, true to true), imports)
    }
}
