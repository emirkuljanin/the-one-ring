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
import kotlin.test.assertFalse

/** Six names share the width of the phone, so they are the first thing that large text breaks. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class BottomBarTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun tabNamesStayWholeWithTheLargestText() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                App(UiTestSupport.demoContainer())
            }
        }
        compose.waitUntilAtLeastOneExists(hasText("Last night"), timeoutMillis = 10_000)
        listOf("Today", "Sleep", "Heart", "SpO2", "Activity", "Device").forEach { name ->
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNode(hasText(name) and hasAnyAncestor(isSelectable()), useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            assertEquals(1, layouts.single().lineCount, name)
            assertFalse(layouts.single().hasVisualOverflow, "$name is cut off")
        }
        compose.onRoot().captureRoboImage(roborazziOptions = UiTestSupport.roborazziOptions)
    }
}
