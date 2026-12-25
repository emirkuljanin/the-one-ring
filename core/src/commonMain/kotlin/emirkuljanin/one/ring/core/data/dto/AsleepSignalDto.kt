package emirkuljanin.one.ring.core.data.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `asleep_signal_json` (docs/data-model.md). Every field is nullable, as in [SummaryDto]. */
@Serializable
data class AsleepSignalDto(
    val error: String? = null,
    val values: List<AsleepSignalValueDto>? = null,
)

/** One value of the ring's asleep signal. */
@Serializable
data class AsleepSignalValueDto(
    val value: Int? = null,
    val count: Int? = null,
    @SerialName("hr_bpm") val hrBpm: Double? = null,
    @SerialName("motion_count") val motionCount: Double? = null,
)
