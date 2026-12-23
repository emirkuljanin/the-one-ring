package emirkuljanin.one.ring.core.domain.model

import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * What the last sync stored about the ring itself.
 * @param serialTail "…1234": the full serial never leaves the mapper
 * @param storedEvents every reading the ring has sent so far
 */
data class RingInfo(
    val serialTail: String?,
    val firmware: String?,
    val storedEvents: Int?,
)

/**
 * The level the ring logged by itself. Nobody asks the ring for it, so it's as old as the last sync or older.
 * @param recordedAt `null` when the ring's clock can't date the reading
 * @param history in %, in time order: the 14 days before the newest reading
 */
@OptIn(ExperimentalTime::class)
data class Battery(
    val percent: Int,
    val recordedAt: Instant?,
    val history: List<TimedValue>,
)
