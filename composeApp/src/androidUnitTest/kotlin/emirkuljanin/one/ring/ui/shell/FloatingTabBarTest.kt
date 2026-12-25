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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import kotlin.math.roundToInt
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The iPhone's glass bar can't run here, so a plain row stands in for it. This checks what the shell does with it.
 * The screen is a short one: a page that fits above the bar would end above it in any case.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK], qualifiers = "w411dp-h480dp-xxhdpi")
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
    fun everyTabGoesOnUnderTheBarAndEndsAboveIt() {
        openApp()
        assertEndsAboveTheBar("Today")
        // Texts that only the filled screens have: a loading one is too short to tell.
        mapOf(
            "Sleep" to "Skin temperature",
            "Heart" to "Nightly average (RMSSD), in ms",
            "Oxygen" to "Average of each night, in %",
            "Activity" to "Motion",
            "Device" to "Diagnostics",
        ).forEach { (tab, text) ->
            compose.onNodeWithText("bar $tab").performClick()
            compose.waitUntilAtLeastOneExists(hasText(text), timeoutMillis = 10_000)
            assertEndsAboveTheBar(tab)
        }
    }

    /** The screens with the key and pairing need more than demo data: a build rule (ConventionsTest) covers them. */
    @Test
    fun theScreensBehindDeviceEndAboveTheBarToo() {
        openApp()
        compose.onNodeWithText("bar Device").performClick()
        mapOf("Your details" to "Weight in kg", "Diagnostics" to "ring-bridge 0.1.0").forEach { (row, text) ->
            compose.waitUntilAtLeastOneExists(hasText(row), timeoutMillis = 10_000)
            compose.onNodeWithText(row).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
            compose.waitUntilAtLeastOneExists(hasText(text), timeoutMillis = 10_000)
            assertEndsAboveTheBar(row)
            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        }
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
        showInsets(WindowInsetsCompat.Type.ime(), bottom = 300.dp)
        assertEquals(300.dp, roomUnderTheForm(), "an empty strip above the keyboard")
        showInsets(WindowInsetsCompat.Type.ime(), bottom = 50.dp)
        assertEquals(BAR, roomUnderTheForm(), "a keyboard lower than the bar")
    }

    /** An iPhone in landscape reports the notch's width on both sides, and nothing at the top. */
    @Test
    fun thePageStaysClearOfTheNotch() {
        openApp()
        showInsets(WindowInsetsCompat.Type.displayCutout(), left = NOTCH, right = NOTCH)
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        val page = compose.onNode(hasScrollAction()).getUnclippedBoundsInRoot()
        assertEquals(NOTCH, page.left)
        assertEquals(NOTCH, screen.right - page.right)
        assertEquals(screen.bottom, page.bottom, "nothing behind the glass")
    }

    @Test
    fun withMaterialsBarThePageAndTheTabsStayClearOfTheNotch() {
        compose.setContent { App(UiTestSupport.demoContainer()) }
        compose.waitUntilAtLeastOneExists(hasText("Last night"), timeoutMillis = 10_000)
        showInsets(WindowInsetsCompat.Type.displayCutout(), left = NOTCH, right = NOTCH)
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        val page = compose.onNode(hasScrollAction()).getUnclippedBoundsInRoot()
        val tabs = compose.onAllNodes(isSelectable()).fetchSemanticsNodes().map { it.boundsInRoot }
        assertEquals(NOTCH, page.left)
        assertEquals(NOTCH, screen.right - page.right)
        with(compose.density) {
            assertTrue(tabs.first().left >= NOTCH.toPx(), "the first tab is under the notch")
            assertTrue(tabs.last().right <= (screen.right - NOTCH).toPx(), "the last tab is under the notch")
        }
    }

    private fun assertEndsAboveTheBar(screen: String) {
        val page = compose.onNode(hasScrollAction())
        val pageEnd = page.getUnclippedBoundsInRoot().bottom
        assertEquals(compose.onRoot().getUnclippedBoundsInRoot().bottom, pageEnd, "$screen: nothing behind the glass")
        val scroll = page.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        assertTrue(scroll.maxValue() > 0f, "$screen fits on the screen, so this can't tell where it ends")

        page.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        compose.waitForIdle()
        val barTop = compose.onNodeWithTag("bar").fetchSemanticsNode().positionInRoot.y.roundToInt()
        val end = page.onChildren().fetchSemanticsNodes().maxOf { it.positionInRoot.y.roundToInt() + it.size.height }
        assertTrue(end <= barTop, "$screen ends at $end px, under the bar that starts at $barTop px")
    }

    private fun roomUnderTheForm(): Dp {
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        compose.waitForIdle()
        val screen = compose.onRoot().getUnclippedBoundsInRoot()
        return screen.bottom - compose.onNodeWithTag("form").getUnclippedBoundsInRoot().bottom
    }

    private fun showInsets(type: Int, left: Dp = 0.dp, right: Dp = 0.dp, bottom: Dp = 0.dp) {
        val sizes = with(compose.density) { Insets.of(left.roundToPx(), 0, right.roundToPx(), bottom.roundToPx()) }
        val insets = WindowInsetsCompat.Builder().setInsets(type, sizes).build()
        compose.runOnUiThread {
            val content = compose.activity.findViewById<ViewGroup>(android.R.id.content)
            ViewCompat.dispatchApplyWindowInsets(content.getChildAt(0), insets)
        }
        compose.waitForIdle()
    }

    private companion object {
        val BAR = 90.dp
        val NOTCH = 60.dp
    }
}
