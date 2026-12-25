package emirkuljanin.one.ring.ui.heart.live

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.theme.LocalChartColors
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.sin
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit

private val PICTURE_HEIGHT = 240.dp
private val CIRCLE = 44.dp
private val OUTERMOST_RING = 114.dp

private const val RIPPLE_DP_PER_S = 30f
private const val RIPPLE_REACH_DP = 150f
private const val RIPPLE_THINS_S = 2.5f
private const val RIPPLE_EXTRA_DP = 2.5f
private const val RIPPLE_OPACITY = 0.9f
private const val SWELL_DP = 5f
private const val SWELL_FADES = 6f
private const val SEARCH_BREATH_S = 2f
private const val SEARCH_SWELL = 0.35f
private const val RING_THIN_DP = 1f
private const val RING_THICK_DP = 4f
private const val RING_FADES = 0.6f

/** What the picture draws around its centre. The times are read while drawing, so a frame costs only the drawing. */
internal sealed interface Ripples {
    data object None : Ripples

    /** One ripple per beat. The times are only of real beats, so their distance shows the pulse. */
    data class Moving(
        val beats: List<LiveBeat>,
        val elapsed: () -> Duration,
    ) : Ripples

    /**
     * @param strengths see `LiveHeartRateUiState.Result.rings`
     * @param progress 0 when they leave the centre, 1 at rest
     */
    data class Settled(
        val strengths: List<Float?>,
        val progress: () -> Float,
    ) : Ripples
}

/**
 * The live pulse: a circle with the number, and ripples that every heartbeat sends out. It never draws an ECG curve,
 * because the ring only tells when the beats were.
 */
@Composable
internal fun RipplePicture(value: String, caption: String, description: String?, ripples: Ripples) = Box(
    Modifier.fillMaxWidth().height(PICTURE_HEIGHT).clipToBounds()
        .clearAndSetSemantics { description?.let { contentDescription = it } },
    contentAlignment = Alignment.Center,
) {
    val blue = LocalChartColors.current.series
    val gold = MaterialTheme.colorScheme.primary
    val inside = MaterialTheme.colorScheme.surface
    Canvas(Modifier.fillMaxSize()) {
        val swell = when (ripples) {
            Ripples.None -> 0f
            is Ripples.Moving -> drawMoving(ripples, blue)
            is Ripples.Settled -> 0f.also { drawSettled(ripples, blue) }
        }
        val radius = CIRCLE + (SWELL_DP * swell).dp
        drawCircle(inside, radius.toPx())
        drawCircle(gold, radius.toPx(), style = Stroke((2 + 2 * swell).dp.toPx()))
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        CircleText(value, 34.dp, FontWeight.SemiBold, MaterialTheme.colorScheme.onSurface)
        CircleText(caption, 12.dp, FontWeight.Normal, MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Sized in dp: it has to stay inside the circle, and is large already when the phone's text is. */
@Composable
private fun CircleText(text: String, size: Dp, weight: FontWeight, color: Color) {
    val textSize = with(LocalDensity.current) { size.toSp() }
    Text(text, color = color, fontSize = textSize, lineHeight = textSize * 1.15f, fontWeight = weight, maxLines = 1)
}

/** @return how far the circle swells: 1 at a beat, then quickly less */
private fun DrawScope.drawMoving(ripples: Ripples.Moving, color: Color): Float {
    val now = ripples.elapsed()
    for (beat in ripples.beats) {
        val age = (now - beat.at).inSeconds()
        val travelled = age * RIPPLE_DP_PER_S
        if (travelled !in 0f..RIPPLE_REACH_DP) continue
        drawCircle(
            color.copy(alpha = RIPPLE_OPACITY * (1 - travelled / RIPPLE_REACH_DP)),
            (CIRCLE + travelled.dp).toPx(),
            style = Stroke((1 + RIPPLE_EXTRA_DP * (1 - age / RIPPLE_THINS_S).coerceAtLeast(0f)).dp.toPx()),
        )
    }
    val last = ripples.beats.lastOrNull()
    return if (last == null || ripples.beats.isPulseLost(now)) {
        SEARCH_SWELL * (1 + sin(now.inSeconds() * 2 * PI.toFloat() / SEARCH_BREATH_S)) / 2
    } else {
        exp(-SWELL_FADES * (now - last.at).inSeconds().coerceAtLeast(0f))
    }
}

/** Far enough apart to stay rings: one per few seconds, not one per beat. A thicker one was a faster pulse. */
private fun DrawScope.drawSettled(ripples: Ripples.Settled, color: Color) {
    val progress = ripples.progress()
    val gap = (OUTERMOST_RING - CIRCLE) / ripples.strengths.size.coerceAtLeast(1)
    ripples.strengths.forEachIndexed { index, strength ->
        if (strength == null) return@forEachIndexed
        val outward = (index + 1f) / ripples.strengths.size
        drawCircle(
            color.copy(alpha = progress * (1 - RING_FADES * outward)),
            (CIRCLE + gap * (index + 1) * progress).toPx(),
            style = Stroke((RING_THIN_DP + (RING_THICK_DP - RING_THIN_DP) * strength).dp.toPx()),
        )
    }
}

private fun Duration.inSeconds(): Float = toDouble(DurationUnit.SECONDS).toFloat()

/** Whole seconds until the end, never below 0. */
internal fun secondsLeft(elapsed: Duration): Int =
    ceil((LIVE_DURATION - elapsed).coerceAtLeast(0.seconds).toDouble(DurationUnit.SECONDS)).toInt()
