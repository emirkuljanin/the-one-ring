package emirkuljanin.one.ring.core.domain.model

/**
 * Heart rate in one hour of the local clock. [lowBpm] and [highBpm] are the 5th and 95th percentile, so one
 * misread beat doesn't become "the peak" (docs/scores.md → Hourly heart rate).
 */
data class HourHeartRate(
    val hour: Int,
    val lowBpm: Double,
    val highBpm: Double,
    val medianBpm: Double,
)
