package emirkuljanin.one.ring.ui.shell

import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import emirkuljanin.one.ring.ui.App
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The iPhone's glass bar can't run here, so a plain row stands in for it. This checks what the shell does with it. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = UiTestSupport.PIXEL_7_PRO)
class FloatingTabBarTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var selectedTab = -1

    private val standIn: FloatingTabBar = { items, selected, onSelect ->
        selectedTab = selected
        Row(Modifier.fillMaxWidth().height(BAR).testTag("bar")) {
            items.forEachIndexed { index, item ->
                TextButton(onClick = { onSelect(index) }, Modifier.weight(1f)) { Text("bar ${item.name}") }
            }
        }
    }

    private fun openApp() {
        compose.setContent { App(UiTestSupport.demoContainer(), standIn) }
        compose.waitUntilAtLeastOneExists(hasText("Last night"), timeoutMillis = 10_000)
    }

    @Test
    fun screensGoOnUnderTheBarAndEndAboveIt() {
        openApp()
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        val bar = compose.onNodeWithTag("bar").getUnclippedBoundsInRoot()
        val page = compose.onNode(hasScrollAction())
        assertEquals(screen.bottom, page.getUnclippedBoundsInRoot().bottom, "nothing to see through the glass")

        page.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        compose.waitForIdle()
        val lastCard = page.onChildren().onLast().getUnclippedBoundsInRoot()
        assertTrue(lastCard.bottom <= bar.top, "the last card stays under the bar: $lastCard, bar $bar")
    }

    @Test
    fun tapsOpenTabsAndTheBarHearsWhichIsOpen() {
        openApp()
        assertEquals(0, selectedTab)
        compose.onNodeWithText("bar Device").performClick()
        compose.waitUntilAtLeastOneExists(hasText("Last sync: 06:00 · 3 h ago"), timeoutMillis = 10_000)
        assertEquals(5, selectedTab)
    }

    @Test
    fun anOpenKeyboardTakesThePlaceOfTheBar() {
        compose.setContent {
            CompositionLocalProvider(LocalTabBarSpace provides BAR) {
                Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).clearOfTabBar()) {
                    Spacer(Modifier.fillMaxWidth().height(2000.dp).testTag("form"))
                }
            }
        }
        assertEquals(BAR, roomUnderTheForm(), "no keyboard")
        openKeyboard(300.dp)
        assertEquals(300.dp, roomUnderTheForm(), "an empty strip above the keyboard")
        openKeyboard(50.dp)
        assertEquals(BAR, roomUnderTheForm(), "a keyboard lower than the bar")
    }

    private fun roomUnderTheForm(): Dp {
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        compose.waitForIdle()
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        return screen.bottom - compose.onNodeWithTag("form").getUnclippedBoundsInRoot().bottom
    }

    private fun openKeyboard(height: Dp) {
        val pixels = with(compose.density) { height.roundToPx() }
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, pixels))
            .build()
        compose.runOnUiThread {
            val content = compose.activity.findViewById<ViewGroup>(android.R.id.content)
            ViewCompat.dispatchApplyWindowInsets(content.getChildAt(0), insets)
        }
        compose.waitForIdle()
    }

    private companion object {
        val BAR = 90.dp
    }
}
