package emirkuljanin.one.ring.core.data.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Partial mirror of `summary_json` (docs/data-model.md). Only the fields the app uses are
 * declared, and every one is nullable: upstream may add or drop fields.
 */
@Serializable
data class SummaryDto(
    val error: String? = null,
    @SerialName("generated_at") val generatedAt: Double? = null,
    val nights: List<NightDto>? = null,
)

/** One sleep period from `summary_json.nights[]`, naps included. */
@Serializable
data class NightDto(
    @SerialName("wake_ymd") val wakeYmd: String? = null,
    @SerialName("start_unix") val startUnix: Long? = null,
    @SerialName("end_unix") val endUnix: Long? = null,
    @SerialName("in_bed_h") val inBedH: Double? = null,
    val rhr: Double? = null,
    @SerialName("hrv_ms") val hrvMs: Double? = null,
    @SerialName("spo2_mean") val spo2Mean: Double? = null,
    val efficiency: Double? = null,
    val metrics: NightMetricsDto? = null,
)

/** `nights[].metrics`. */
@Serializable
data class NightMetricsDto(
    @SerialName("asleep_min") val asleepMin: Double? = null,
)
