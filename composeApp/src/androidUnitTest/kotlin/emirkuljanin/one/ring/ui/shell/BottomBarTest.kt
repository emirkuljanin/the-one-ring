package emirkuljanin.one.ring.ui.shell

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.github.takahirom.roborazzi.captureRoboImage
import emirkuljanin.one.ring.ui.App
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

/** Six names share the width of the phone, so they are the first thing that large text breaks. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class BottomBarTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun tabNamesStayWholeAndEqualWithTheLargestText() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                App(UiTestSupport.demoContainer())
            }
        }
        compose.waitUntilAtLeastOneExists(hasText("Last night"), timeoutMillis = 10_000)
        val sizes = listOf("Today", "Sleep", "Heart", "Oxygen", "Activity", "Device").map { name ->
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNode(hasText(name) and hasAnyAncestor(isSelectable()), useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val layout = layouts.single()
            // A name that is too wide ends early: the overflow flags and the line count don't show that.
            assertEquals(name.length, layout.getLineEnd(0), "$name is cut off")
            layout.layoutInput.style.fontSize
        }
        assertEquals(1, sizes.distinct().size, "sizes: $sizes")
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }
}
