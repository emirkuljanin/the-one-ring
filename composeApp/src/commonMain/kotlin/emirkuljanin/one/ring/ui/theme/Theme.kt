package emirkuljanin.one.ring.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import emirkuljanin.one.ring.core.domain.model.SleepStage

// Placeholder palette: a warm gold accent on neutral surfaces. Real design tokens
// arrive in phase 3 (see the compose-ui skill).
private val Gold = Color(0xFFC9A227)
private val GoldDark = Color(0xFFE2C25A)

private val LightColors = lightColorScheme(primary = Gold, secondary = Color(0xFF6B5E3C))
private val DarkColors = darkColorScheme(primary = GoldDark, secondary = Color(0xFFCFC2A0))

/** Sleep stage colours: one blue ramp, strongest for deep sleep, and a neutral gray for awake. */
@Immutable
data class StageColors(
    val deep: Color,
    val light: Color,
    val rem: Color,
    val awake: Color,
) {
    operator fun get(stage: SleepStage): Color = when (stage) {
        SleepStage.Deep -> deep
        SleepStage.Light -> light
        SleepStage.Rem -> rem
        SleepStage.Awake -> awake
    }
}

/** Charts with a single series: ramp step 450, which reads on light and on dark. */
val SeriesColor = Color(0xFF257DE0)

// Ramp steps 600, 450 and 300, reversed on dark so that deep keeps the strongest contrast.
private val LightStages =
    StageColors(deep = Color(0xFF1757AC), light = SeriesColor, rem = Color(0xFF6AABF1), awake = Color(0xFF8C8C8C))
private val DarkStages =
    StageColors(deep = Color(0xFF6AABF1), light = SeriesColor, rem = Color(0xFF1757AC), awake = Color(0xFF9A9A9A))

val LocalStageColors = staticCompositionLocalOf { LightStages }

@Composable
fun OneRingTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalStageColors provides if (darkTheme) DarkStages else LightStages) {
        MaterialTheme(colorScheme = if (darkTheme) DarkColors else LightColors, content = content)
    }
}
