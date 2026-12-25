package emirkuljanin.one.ring.ui.heart.live

import emirkuljanin.one.ring.core.HeartBeat
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** One ring of the result picture stands for this much time. */
private val RING_TIME = 5.seconds

/** With fewer beats the pulse of that time is a guess: then its ring is left out. */
private const val RING_BEATS = 2

/** A pulse that hardly changes should look like it: full thickness needs this many bpm more than the slowest. */
private const val FULL_RANGE_BPM = 10.0
private const val MS_PER_MINUTE = 60_000

/** After this long without a beat, the last number says nothing about now. */
private val PULSE_LOST = 5.seconds

internal fun List<LiveBeat>.heartBeats(): List<HeartBeat> = map { HeartBeat(it.intervalMs) }

/** The pulse was found, but the ring has lost it since. */
internal fun List<LiveBeat>.isPulseLost(elapsed: Duration): Boolean =
    lastOrNull()?.let { elapsed - it.at > PULSE_LOST } == true

/** The beats since the ring last found the pulse: older ones belong to another moment. */
internal fun List<LiveBeat>.sinceLastGap(): List<LiveBeat> {
    val found = (1..lastIndex).lastOrNull { this[it].at - this[it - 1].at > PULSE_LOST }
    return if (found == null) this else drop(found)
}

/**
 * The pulse of every few seconds, from the first to the last that has one: 0 for the slowest, up to 1 for the
 * fastest, null where the ring found too few beats (docs/scores.md → Live heart rate).
 */
internal fun List<LiveBeat>.toRings(): List<Float?> {
    val paces = groupBy { (it.at / RING_TIME).toInt() }
        .filterValues { it.size >= RING_BEATS }
        .mapValues { (_, beats) -> MS_PER_MINUTE / beats.map { it.intervalMs }.average() }
    val slowest = paces.values.minOrNull() ?: return emptyList()
    val range = maxOf(paces.values.max() - slowest, FULL_RANGE_BPM)
    return (paces.keys.min()..paces.keys.max()).map { time -> paces[time]?.let { ((it - slowest) / range).toFloat() } }
}
