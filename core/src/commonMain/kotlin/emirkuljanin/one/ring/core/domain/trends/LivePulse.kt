package emirkuljanin.one.ring.core.domain.trends

import emirkuljanin.one.ring.core.HeartBeat
import kotlin.math.roundToInt

/** How many beats one pulse value is taken over: a single interval jumps with every breath. */
const val LIVE_PULSE_BEATS = 5

private const val MS_PER_MINUTE = 60_000

/** What a live measurement found, in bpm (docs/scores.md → Live heart rate). */
data class LivePulse(
    val average: Int,
    val lowest: Int,
    val highest: Int,
)

/** The pulse over the newest beats, or null before there are [LIVE_PULSE_BEATS]. */
fun List<HeartBeat>.pulseNow(): Int? = takeLast(LIVE_PULSE_BEATS).takeIf { it.size == LIVE_PULSE_BEATS }?.bpm()

/** Lowest and highest of [LIVE_PULSE_BEATS] beats in a row. Null with fewer beats than that. */
fun List<HeartBeat>.livePulse(): LivePulse? {
    val windows = windowed(LIVE_PULSE_BEATS) { it.bpm() }
    return if (windows.isEmpty()) null else LivePulse(bpm(), windows.min(), windows.max())
}

/** Beats per minute over their whole time. Averaging a pulse per beat would count the quick ones too much. */
private fun List<HeartBeat>.bpm(): Int = (MS_PER_MINUTE * size.toDouble() / sumOf { it.intervalMs }).roundToInt()
