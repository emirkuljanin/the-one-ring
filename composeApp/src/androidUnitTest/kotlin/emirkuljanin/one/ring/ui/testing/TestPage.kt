package emirkuljanin.one.ring.ui.testing

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import emirkuljanin.one.ring.ui.theme.OneRingTheme

/** The theme and the page background that `AppShell` gives every screen, so a golden shows the real colours. */
@Composable
internal fun TestPage(
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    fontScale: Float = 1f,
    content: @Composable () -> Unit,
) = CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
    OneRingTheme(darkTheme = dark) {
        Surface(modifier, color = MaterialTheme.colorScheme.background, content = content)
    }
}
