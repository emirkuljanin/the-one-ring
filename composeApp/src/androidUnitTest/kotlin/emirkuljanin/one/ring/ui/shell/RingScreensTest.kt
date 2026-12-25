package emirkuljanin.one.ring.ui.shell

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import emirkuljanin.one.ring.ui.App
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The sync on opening the app stays away from pairing, key backup and key import: the shell says when one is open. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class RingScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun theShellSaysWhenAScreenNeedsTheRing() {
        val openSync = UiTestSupport.demoContainer().also { compose.setContent { App(it) } }.openSync
        fun assertNeedsRing(expected: Boolean) =
            compose.runOnIdle { assertEquals(expected, openSync.screenNeedsRing.value) }

        compose.onNode(hasText("Device") and hasClickAction()).performClick()
        assertNeedsRing(false)
        compose.onNodeWithText("Pair ring").performScrollTo().performClick()
        assertNeedsRing(true)
        compose.onNode(hasText("Today") and hasClickAction()).performClick()
        assertNeedsRing(false)
    }
}
