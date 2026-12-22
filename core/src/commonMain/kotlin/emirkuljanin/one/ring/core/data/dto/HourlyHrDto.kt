package emirkuljanin.one.ring.core.data.dto

import kotlinx.serialization.Serializable

/** Partial mirror of `hourly_hr_json` (docs/data-model.md). Every field is nullable, as in [SummaryDto]. */
@Serializable
data class HourlyHrDto(
    val error: String? = null,
    val hours: List<HourDto>? = null,
)

/** One hour with heartbeats. Hours without any are left out. */
@Serializable
data class HourDto(
    val ymd: String? = null,
    val hour: Int? = null,
    val low: Double? = null,
    val high: Double? = null,
    val median: Double? = null,
)
