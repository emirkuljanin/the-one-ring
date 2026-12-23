package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.data.dto.DeviceDto
import emirkuljanin.one.ring.core.domain.model.Battery
import emirkuljanin.one.ring.core.domain.model.RingInfo
import emirkuljanin.one.ring.core.security.redactSerial
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private const val SECONDS_PER_HOUR = 3600
private const val FULL_PERCENT = 100

internal fun DeviceDto.ringInfo(): RingInfo? = RingInfo(serial?.let(::redactSerial), firmware, totalEvents)
    .takeIf { it != RingInfo(null, null, null) }

/**
 * Upstream's headline is the newest reading it can date, so the history's last point has its exact time. Only the
 * history leaves out levels that can't be true, so without a headline its last point counts.
 */
@OptIn(ExperimentalTime::class)
internal fun DeviceDto.battery(generatedAtS: Double?): Battery? {
    val history = batteryHistory.orEmpty().mapNotNull(::timedValue).sortedBy { it.unixS }
    val percent = batteryPct?.takeIf { it in 0..FULL_PERCENT } ?: history.lastOrNull()?.value?.roundToInt()
    val recordedAtS = history.lastOrNull()?.unixS
        ?: generatedAtS?.let { now -> batteryFreshHours?.let { (now - it * SECONDS_PER_HOUR).roundToLong() } }
    return percent?.let { Battery(it, recordedAtS?.let(Instant::fromEpochSeconds), history) }
}
