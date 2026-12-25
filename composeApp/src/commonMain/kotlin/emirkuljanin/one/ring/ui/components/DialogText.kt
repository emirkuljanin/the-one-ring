package emirkuljanin.one.ring.ui.components

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.shell.LocalTabBarSpace
import emirkuljanin.one.ring.ui.shell.clearOfTabBar

/**
 * The text of a dialog. It scrolls where the screen is too low for all of it, as in landscape or with larger text:
 * Material's own dialog would cut it off.
 */
@Composable
internal fun DialogText(text: String) {
    // A dialog lies above the tab bar, so it needs no room for it.
    CompositionLocalProvider(LocalTabBarSpace provides 0.dp) {
        Text(text, Modifier.verticalScroll(rememberScrollState()).clearOfTabBar())
    }
}
