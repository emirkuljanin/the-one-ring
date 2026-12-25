package emirkuljanin.one.ring.ui.shell

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import emirkuljanin.one.ring.ui.App
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Android ends the app in the background, and the user comes back. The whole app in demo mode, rebuilt from its saved
 * state.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class PickedDateRestoredTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val restoration by lazy { StateRestorationTester(compose) }

    @Before
    fun openApp() {
        restoration.setContent {
            // A new store after each restore, so no ViewModel survives: only what was saved comes back.
            val owner = remember {
                object : ViewModelStoreOwner {
                    override val viewModelStore = ViewModelStore()
                }
            }
            val container = remember { UiTestSupport.demoContainer() }
            CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { App(container) }
        }
        waitFor(hasContentDescription("Last night: asleep", substring = true))
    }

    private fun waitFor(matcher: SemanticsMatcher) = compose.waitUntilAtLeastOneExists(matcher, timeoutMillis = 10_000)

    private fun tab(name: String) = compose.onNode(hasText(name) and isSelectable())

    private fun tapArrow(description: String) {
        waitFor(hasContentDescription(description))
        compose.onNode(hasContentDescription(description) and hasClickAction()).performClick()
    }

    private fun openMotion() {
        compose.onNode(hasText("Motion") and hasClickAction() and !isSelectable()).performScrollTo().performClick()
        waitFor(hasText("Thu 17 Dec"))
    }

    @Test
    fun theNightPickedOnSleep() {
        tab("Sleep").performClick()
        tapArrow("Previous night")
        waitFor(hasText("Night to Thu 17 Dec"))

        restoration.emulateSavedInstanceStateRestore()
        waitFor(hasText("Night to Thu 17 Dec"))
        tab("Sleep").assertIsSelected()

        // A tab that isn't open is saved too.
        tab("Today").performClick()
        restoration.emulateSavedInstanceStateRestore()
        tab("Sleep").performClick()
        waitFor(hasText("Night to Thu 17 Dec"))
    }

    @Test
    fun theDayPickedAfterOpeningActivityFromMotion() {
        openMotion()
        tapArrow("Previous day")
        waitFor(hasText("Wed 16 Dec"))

        restoration.emulateSavedInstanceStateRestore()
        waitFor(hasText("Wed 16 Dec"))
        tab("Activity").assertIsSelected()
    }

    @Test
    fun todayPickedAfterOpeningActivityFromMotion() {
        openMotion()
        tapArrow("Next day")
        waitFor(hasText("Today") and !isSelectable())

        restoration.emulateSavedInstanceStateRestore()
        waitFor(hasContentDescription("Previous day"))
        tab("Activity").assertIsSelected()
        compose.onNodeWithText("Thu 17 Dec").assertDoesNotExist()
    }
}
