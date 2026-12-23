package emirkuljanin.one.ring.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.contentColorFor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import emirkuljanin.one.ring.core.domain.model.SleepStage
import emirkuljanin.one.ring.ui.charts.BAND_ALPHA
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** WCAG contrast: 4.5 for text, 3 for controls and chart marks. */
private const val TEXT = 4.5f
private const val MARK = 3f

/** Distance in OKLab × 100. From about 8 on, two neighbouring marks are told apart. */
private const val APART = 10.0

class PaletteTest {
    private val schemes = mapOf("light" to LightColors, "dark" to DarkColors)
    private val charts = mapOf("light" to LightChartColors, "dark" to DarkChartColors)

    /** Everything text is written on. */
    private fun ColorScheme.surfaces() = listOf(
        background,
        surface,
        surfaceContainer,
        surfaceContainerHigh,
        surfaceContainerHighest,
    )

    @Test
    fun textIsReadableOnEverySurface() = schemes.forEach { (mode, scheme) ->
        val texts = with(scheme) {
            mapOf(
                "onSurface" to onSurface,
                "onSurfaceVariant" to onSurfaceVariant,
                "primary" to primary,
                "secondary" to secondary,
                "error" to error,
            )
        }
        texts.forEach { (name, text) ->
            scheme.surfaces().forEach { assertContrast(TEXT, text, it, "$mode $name") }
        }
    }

    @Test
    fun textIsReadableOnFilledControls() = schemes.forEach { (mode, scheme) ->
        with(scheme) {
            assertContrast(TEXT, onPrimary, primary, "$mode primary")
            assertContrast(TEXT, onPrimaryContainer, primaryContainer, "$mode primaryContainer")
            assertContrast(TEXT, onSecondary, secondary, "$mode secondary")
            assertContrast(TEXT, onSecondaryContainer, secondaryContainer, "$mode secondaryContainer")
            assertContrast(TEXT, onTertiary, tertiary, "$mode tertiary")
            assertContrast(TEXT, onTertiaryContainer, tertiaryContainer, "$mode tertiaryContainer")
            assertContrast(TEXT, onError, error, "$mode error")
            assertContrast(TEXT, onErrorContainer, errorContainer, "$mode errorContainer")
            assertContrast(TEXT, inverseOnSurface, inverseSurface, "$mode inverseSurface")
        }
    }

    /** Material looks the text colour up by background: a role with the same colour could answer instead. */
    @Test
    fun cardsHaveTheFullTextColour() = schemes.forEach { (mode, scheme) ->
        scheme.surfaces().forEach { assertEquals(scheme.onSurface, scheme.contentColorFor(it), mode) }
    }

    @Test
    fun controlsAreVisibleOnEverySurface() = schemes.forEach { (mode, scheme) ->
        scheme.surfaces().forEach { assertContrast(MARK, scheme.outline, it, "$mode outline") }
    }

    @Test
    fun chartMarksAreVisibleAlsoOnThePickedDay() = charts.forEach { (mode, colors) ->
        val marks = SleepStage.entries.map { it.name to colors.stages[it] } + ("series" to colors.series)
        marks.forEach { (name, mark) ->
            listOf(schemes.getValue(mode).surface, colors.selection).forEach {
                assertContrast(MARK, mark, it, "$mode $name")
            }
        }
    }

    /** The frame and the label of the picked day. The fill alone is too pale to show the pick. */
    @Test
    fun thePickedDayStandsOut() = charts.forEach { (mode, colors) ->
        with(schemes.getValue(mode)) {
            listOf(surface, colors.selection).forEach { assertContrast(TEXT, primary, it, "$mode picked day") }
        }
    }

    /** The band itself is deliberately faint. */
    @Test
    fun theLineIsVisibleOnItsUsualRange() = charts.forEach { (mode, colors) ->
        val band = colors.series.copy(alpha = BAND_ALPHA).compositeOver(schemes.getValue(mode).surface)
        assertContrast(MARK, colors.series, band, "$mode line on its band")
    }

    @Test
    fun deepSleepIsTheStrongestBlueAndRemThePalest() = charts.forEach { (mode, colors) ->
        val surface = schemes.getValue(mode).surface
        val ramp = with(colors.stages) { listOf(deep, light, rem) }.map { contrast(it, surface) }
        assertEquals(ramp.sortedDescending(), ramp, mode)
    }

    @Test
    fun sleepStagesStayApartWhenColourBlind() = charts.forEach { (mode, colors) ->
        val stages = SleepStage.entries
        stages.forEachIndexed { i, one ->
            stages.drop(i + 1).forEach { other ->
                visions.forEach { (vision, matrix) ->
                    val distance = distance(colors.stages[one], colors.stages[other], matrix)
                    assertTrue(distance >= APART, "$mode, $vision: $one and $other are $distance apart")
                }
            }
        }
    }
}

private fun contrast(a: Color, b: Color): Float {
    val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
    return (light + 0.05f) / (dark + 0.05f)
}

private fun assertContrast(least: Float, mark: Color, behind: Color, what: String) {
    val contrast = contrast(mark, behind)
    assertTrue(contrast >= least, "$what: $contrast is below $least")
}

private typealias Matrix = List<List<Double>>

/**
 * How linear RGB looks without one kind of cone. Machado, Oliveira and Fernandes, "A Physiologically-based Model for
 * Simulation of Color Vision Deficiency" (2009), severity 1.
 */
private val visions: Map<String, Matrix> = mapOf(
    "full colour vision" to listOf(listOf(1.0, 0.0, 0.0), listOf(0.0, 1.0, 0.0), listOf(0.0, 0.0, 1.0)),
    "protanopia" to listOf(
        listOf(0.152286, 1.052583, -0.204868),
        listOf(0.114503, 0.786281, 0.099216),
        listOf(-0.003882, -0.048116, 1.051998),
    ),
    "deuteranopia" to listOf(
        listOf(0.367322, 0.860646, -0.227968),
        listOf(0.280085, 0.672501, 0.047413),
        listOf(-0.011820, 0.042940, 0.968881),
    ),
    "tritanopia" to listOf(
        listOf(1.255528, -0.076749, -0.178779),
        listOf(-0.078411, 0.930809, 0.147602),
        listOf(0.004733, 0.691367, 0.303900),
    ),
)

private fun distance(a: Color, b: Color, vision: Matrix): Double =
    100 * sqrt(oklab(a, vision).zip(oklab(b, vision)) { x, y -> (x - y).pow(2) }.sum())

private operator fun Matrix.times(vector: List<Double>) = map { row -> row.zip(vector) { m, v -> m * v }.sum() }

/** Björn Ottosson's OKLab: equal distances look about equally different. */
private fun oklab(color: Color, vision: Matrix): List<Double> {
    val linear = listOf(color.red, color.green, color.blue).map {
        if (it <= 0.04045f) it / 12.92 else ((it + 0.055) / 1.055).pow(2.4)
    }
    return toLab * (toCones * (vision * linear).map { it.coerceIn(0.0, 1.0) }).map { cbrt(it) }
}

private val toCones: Matrix = listOf(
    listOf(0.4122214708, 0.5363325363, 0.0514459929),
    listOf(0.2119034982, 0.6806995451, 0.1073969566),
    listOf(0.0883024619, 0.2817188376, 0.6299787005),
)
private val toLab: Matrix = listOf(
    listOf(0.2104542553, 0.7936177850, -0.0040720468),
    listOf(1.9779984951, -2.4285922050, 0.4505937099),
    listOf(0.0259040371, 0.7827717662, -0.8086757660),
)
