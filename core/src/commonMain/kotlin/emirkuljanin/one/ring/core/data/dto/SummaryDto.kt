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
    val device: DeviceDto? = null,
    /** Keyed by local date. */
    @SerialName("activity_daily") val activityDaily: Map<String, ActivityDayDto>? = null,
    /** Keyed by local date: 96 quarter-hours each. */
    @SerialName("activity_profile") val activityProfile: Map<String, List<Double?>>? = null,
    val profile: ProfileDto? = null,
    @SerialName("sleep_debt") val sleepDebt: SleepDebtDto? = null,
    /** Ours, not upstream's: `staging.rs` in `ring-bridge`. */
    @SerialName("asleep_signal") val asleepSignal: List<AsleepSignalDto>? = null,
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
    @SerialName("skin_temp") val skinTemp: Double? = null,
    @SerialName("breath_rate") val breathRate: Double? = null,
    val efficiency: Double? = null,
    @SerialName("deep_pct") val deepPct: Double? = null,
    @SerialName("light_pct") val lightPct: Double? = null,
    @SerialName("rem_pct") val remPct: Double? = null,
    @SerialName("wake_pct") val wakePct: Double? = null,
    /** One stage code per 30 s. */
    @SerialName("stages_full") val stagesFull: List<Int>? = null,
    /** Start of `stages_full`. Upstream sends a float here, unlike `start_unix`. */
    @SerialName("stages_t0_unix") val stagesT0Unix: Double? = null,
    /** `"ring"`, `"nssa"`, `"signals"` (our estimate) or null. */
    @SerialName("staging_source") val stagingSource: String? = null,
    val metrics: NightMetricsDto? = null,
    @SerialName("series_t") val seriesT: NightSeriesDto? = null,
)

/** `nights[].metrics`. */
@Serializable
data class NightMetricsDto(@SerialName("asleep_min") val asleepMin: Double? = null)

/** `nights[].series_t`: each point is `[unix_s, value]`. */
@Serializable
data class NightSeriesDto(val spo2: List<List<Double?>>? = null)

/** `device`. Upstream also sends the MAC address: it's never read. */
@Serializable
data class DeviceDto(
    val measuring: List<MeasuringDto>? = null,
    val serial: String? = null,
    val firmware: String? = null,
    @SerialName("total_events") val totalEvents: Int? = null,
    @SerialName("battery_pct") val batteryPct: Int? = null,
    /** Age of the newest reading, rounded to 0.1 h. */
    @SerialName("battery_fresh_hours") val batteryFreshHours: Double? = null,
    /** Each point is `[unix_s, percent]`. */
    @SerialName("battery_history") val batteryHistory: List<List<Double?>>? = null,
)

/** `device.measuring[]`: whether the ring takes this measurement. */
@Serializable
data class MeasuringDto(
    val feature: String? = null,
    val on: Boolean? = null,
)

/** `activity_daily[date]`. */
@Serializable
data class ActivityDayDto(
    val steps: Double? = null,
    @SerialName("active_kcal") val activeKcal: Double? = null,
    @SerialName("total_kcal") val totalKcal: Double? = null,
    @SerialName("distance_m") val distanceM: Double? = null,
)

/** `profile`: who upstream made the calories for. */
@Serializable
data class ProfileDto(
    /** "F", "M" or "O". */
    val sex: String? = null,
    val age: Double? = null,
    @SerialName("weight_kg") val weightKg: Double? = null,
)

/** `sleep_debt`: only the personal need, never upstream's debt (docs/product.md → Scores). */
@Serializable
data class SleepDebtDto(@SerialName("need_h") val needH: Double? = null)

/** `asleep_signal[]`: one value of the ring's asleep signal. */
@Serializable
data class AsleepSignalDto(
    val value: Int? = null,
    val count: Int? = null,
    @SerialName("hr_bpm") val hrBpm: Double? = null,
    @SerialName("motion_count") val motionCount: Double? = null,
)
