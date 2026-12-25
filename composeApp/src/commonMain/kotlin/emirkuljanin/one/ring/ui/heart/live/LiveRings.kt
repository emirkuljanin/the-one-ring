package emirkuljanin.one.ring.ui.heart.live

import emirkuljanin.one.ring.core.HeartBeat
import kotlin.time.Duration.Companion.seconds

/** One ring of the result picture stands for this much time. */
private val RING_TIME = 5.seconds

internal fun List<LiveBeat>.heartBeats(): List<HeartBeat> = map { HeartBeat(it.intervalMs) }

/** A pulse that hardly changes should look like it: full thickness needs this many bpm more than the slowest. */
private const val FULL_RANGE_BPM = 10.0
private const val MS_PER_MINUTE = 60_000

/** The pulse of every few seconds: 0 for the slowest, up to 1 for the fastest. */
internal fun List<LiveBeat>.toRings(): List<Float> {
    val paces = groupBy { (it.at / RING_TIME).toInt() }.entries.sortedBy { it.key }
        .map { (_, beats) -> MS_PER_MINUTE / beats.map { it.intervalMs }.average() }
    val slowest = paces.minOrNull() ?: return emptyList()
    val range = maxOf(paces.max() - slowest, FULL_RANGE_BPM)
    return paces.map { ((it - slowest) / range).toFloat() }
}
