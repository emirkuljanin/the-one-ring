package emirkuljanin.one.ring.ui.shell

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp

/** One tab, for a bar that the shell doesn't draw itself. */
class TabBarItem(
    val name: String,
    val icon: ImageVector,
)

/**
 * A tab bar that the phone draws itself and that the screens scroll under: the glass one of iOS 26. It only shows the
 * tabs. Which one is open stays with the shared navigation. `selected` is an index in `items`, or -1 for none.
 */
typealias FloatingTabBar = @Composable (items: List<TabBarItem>, selected: Int, onSelect: (Int) -> Unit) -> Unit

/** How much of the screen's bottom a [FloatingTabBar] covers. Zero with Material's bar, which the screens end above. */
internal val LocalTabBarSpace = compositionLocalOf { 0.dp }

/** What is left for the screens when they run on under a [FloatingTabBar]: still clear of the notch at the sides. */
@Composable
internal fun PaddingValues.withoutBottom(): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(calculateStartPadding(direction), calculateTopPadding(), calculateEndPadding(direction))
}

/**
 * Room at the end of a scrolling screen, so its last card can be scrolled out from under a [FloatingTabBar]. An open
 * keyboard covers the bar, and `imePadding()` already makes room for the keyboard: only what is left is added.
 */
@Composable
internal fun Modifier.clearOfTabBar(): Modifier {
    val bar = LocalTabBarSpace.current
    if (bar == 0.dp) return this
    val keyboard = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val space = (bar - keyboard).coerceAtLeast(0.dp)
    return padding(bottom = space).consumeWindowInsets(PaddingValues(bottom = space))
}
