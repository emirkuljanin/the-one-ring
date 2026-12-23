package emirkuljanin.one.ring.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import emirkuljanin.one.ring.core.domain.model.SleepStage

// The app's only colours. Gold is for what can be tapped or is selected, blue is for data, and everything else is
// a warm neutral. PaletteTest calculates that text, controls and chart marks stay readable, also when colour-blind.
// `surfaceVariant` must differ from `surfaceContainerHighest`: Material looks up the text colour of a filled card by
// its background, finds `surfaceVariant` first and would give the whole card the softer text.
// `androidApp/src/main/res/values*/colors.xml` repeats `background` for the moment before the first frame.

internal val LightColors = lightColorScheme(
    primary = Color(0xFF7C5800),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDEA6),
    onPrimaryContainer = Color(0xFF271900),
    inversePrimary = Color(0xFFEBBF4C),
    secondary = Color(0xFF6D5C3F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF7E0BB),
    onSecondaryContainer = Color(0xFF261904),
    tertiary = Color(0xFF8C4F18),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDCC2),
    onTertiaryContainer = Color(0xFF5C2E00),
    background = Color(0xFFF8F7F5),
    onBackground = Color(0xFF1C1B19),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1C1B19),
    surfaceVariant = Color(0xFFE6E3DD),
    onSurfaceVariant = Color(0xFF4A4741),
    surfaceTint = Color(0xFF7C5800),
    inverseSurface = Color(0xFF32312E),
    inverseOnSurface = Color(0xFFF4F2EE),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF8C1D18),
    outline = Color(0xFF7A766D),
    outlineVariant = Color(0xFFCFCBC3),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFDEDCD8),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F5F2),
    surfaceContainer = Color(0xFFF3F1EE),
    surfaceContainerHigh = Color(0xFFEFEDEA),
    surfaceContainerHighest = Color(0xFFECEAE6),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFFEBBF4C),
    onPrimary = Color(0xFF412D00),
    primaryContainer = Color(0xFF5E4200),
    onPrimaryContainer = Color(0xFFFFDEA6),
    inversePrimary = Color(0xFF7C5800),
    secondary = Color(0xFFDAC4A0),
    onSecondary = Color(0xFF3C2E15),
    secondaryContainer = Color(0xFF54452A),
    onSecondaryContainer = Color(0xFFF7E0BB),
    tertiary = Color(0xFFFFB780),
    onTertiary = Color(0xFF4C2700),
    tertiaryContainer = Color(0xFF6D3A05),
    onTertiaryContainer = Color(0xFFFFDCC2),
    background = Color(0xFF121110),
    onBackground = Color(0xFFE8E6E1),
    surface = Color(0xFF1C1B19),
    onSurface = Color(0xFFE8E6E1),
    surfaceVariant = Color(0xFF3A3835),
    onSurfaceVariant = Color(0xFFCFCBC3),
    surfaceTint = Color(0xFFEBBF4C),
    inverseSurface = Color(0xFFE8E6E1),
    inverseOnSurface = Color(0xFF32312E),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
    outline = Color(0xFF96928A),
    outlineVariant = Color(0xFF4A4741),
    surfaceBright = Color(0xFF3A3835),
    surfaceDim = Color(0xFF121110),
    surfaceContainerLowest = Color(0xFF0D0C0B),
    surfaceContainerLow = Color(0xFF1C1B19),
    surfaceContainer = Color(0xFF201F1D),
    surfaceContainerHigh = Color(0xFF2A2926),
    surfaceContainerHighest = Color(0xFF32312E),
)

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

/** What Material has no role for: the colours of the data. */
@Immutable
data class ChartColors(
    /** Charts with a single series. */
    val series: Color,
    /** Behind the picked day or night. Pale enough for every mark on it. */
    val selection: Color,
    val stages: StageColors,
)

private val LightBlue = Color(0xFF1B64BE)
private val DarkBlue = Color(0xFF5EA4EE)

internal val LightChartColors = ChartColors(
    series = LightBlue,
    selection = Color(0xFFF0EFEB),
    stages = StageColors(
        deep = Color(0xFF0E3D7E),
        light = LightBlue,
        rem = Color(0xFF2F87E8),
        awake = Color(0xFF888680),
    ),
)

/** The ramp is reversed on dark, so that deep keeps the strongest contrast. */
internal val DarkChartColors = ChartColors(
    series = DarkBlue,
    selection = Color(0xFF2A2926),
    stages = StageColors(
        deep = Color(0xFFB6D5F8),
        light = DarkBlue,
        rem = Color(0xFF2B7AD8),
        awake = Color(0xFF99968F),
    ),
)
