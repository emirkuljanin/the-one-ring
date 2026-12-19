package emirkuljanin.one.ring.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Placeholder palette: a warm gold accent on neutral surfaces. Real design tokens
// arrive in phase 3 (see the compose-ui skill).
private val Gold = Color(0xFFC9A227)
private val GoldDark = Color(0xFFE2C25A)

private val LightColors = lightColorScheme(primary = Gold, secondary = Color(0xFF6B5E3C))
private val DarkColors = darkColorScheme(primary = GoldDark, secondary = Color(0xFFCFC2A0))

@Composable
fun OneRingTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
}
