package emirkuljanin.one.ring.core.domain.model

import kotlinx.datetime.LocalDate
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * The decoded dashboard summary, as clean domain types. Units are in the names, and `null`
 * means "not measured".
 */
@OptIn(ExperimentalTime::class)
data class Summary(
    /** Every sleep period, naps included, oldest first. */
    val nights: List<Night>,
    /** When Rust computed the summary. */
    val generatedAt: Instant?,
    /**
     * `false` when the ring has sent no SpO2 for about 10 days. That usually means it is switched off, but upstream
     * infers it from the data. `null` when upstream doesn't say.
     */
    val spo2MeasurementOn: Boolean? = null,
    /** Oldest first. Days without data are missing. */
    val activityDays: List<ActivityDay> = emptyList(),
    val caloriesFor: CaloriesFor = CaloriesFor.Unknown,
    /** Upstream's personal need: the usual time asleep of the last 3 months, between 7 and 9 h, or 8 h at first. */
    val sleepNeedHours: Double? = null,
    /** `null` when nothing about the ring is known yet. */
    val ring: RingInfo? = null,
    /** `null` when the ring hasn't logged a level yet. */
    val battery: Battery? = null,
    /** In order of value. A value the ring never sent is missing. `null` when it couldn't be read. */
    val asleepSignal: List<AsleepSignal>? = null,
) {
    /** One main sleep per wake date, oldest first (docs/scores.md → Main sleep). */
    val mainSleeps: List<Night> by lazy { selectMainSleeps(nights) }

    /** The newest main sleep, the "last night" of every screen. */
    val lastNight: Night? get() = mainSleeps.lastOrNull()
}

/** Whose weight, age and sex upstream really used. */
enum class CaloriesFor {
    User,

    /** Upstream's: a man of 30 and 75 kg. */
    DefaultPerson,

    /** Upstream doesn't say, or it used details we didn't ask for. */
    Unknown,
}

/** One sleep period. The day it belongs to is its wake date. */
data class Night(
    val wakeDate: LocalDate,
    val startUnixS: Long?,
    val endUnixS: Long?,
    val inBedHours: Double?,
    val asleepMin: Double?,
    val efficiencyPct: Double?,
    val restingHrBpm: Double?,
    val hrvRmssdMs: Double?,
    val spo2Percent: Double?,
    /** `null` when the night has no stages, or no known start. */
    val hypnogram: Hypnogram? = null,
    val stageMinutes: StageMinutes? = null,
    /** In %, in time order. Empty when it wasn't measured. */
    val spo2Curve: List<TimedValue> = emptyList(),
    val skinTemperatureC: Double? = null,
    val breathsPerMin: Double? = null,
    /** The ring sent no stages: they are estimated from heart rate, movement and its asleep signal. */
    val stagesEstimated: Boolean = false,
) {
    /** From bedtime to wake time. [inBedHours] is rounded to 0.1 h, so it only fills in when a time is missing. */
    val inBedMin: Double?
        get() = if (startUnixS != null && endUnixS != null && endUnixS > startUnixS) {
            (endUnixS - startUnixS) / SECONDS_PER_MINUTE
        } else {
            inBedHours?.times(MINUTES_PER_HOUR)
        }

    /** `null` for a night that is only partly staged: the minutes would be too low. */
    val deepSleepMin: Double? get() = stageMinutes?.takeIf { it.isComplete }?.deep

    /** `null` like [deepSleepMin]. */
    val remSleepMin: Double? get() = stageMinutes?.takeIf { it.isComplete }?.rem

    private companion object {
        const val SECONDS_PER_MINUTE = 60.0
        const val MINUTES_PER_HOUR = 60
    }
}

/** Main sleep = in bed for at least 3 hours; it's upstream's MIN_BASELINE_SLEEP_DS. */
const val MAIN_SLEEP_MIN_IN_BED_HOURS: Double = 3.0

/**
 * For each wake date, the longest night with at least [MAIN_SLEEP_MIN_IN_BED_HOURS] in bed.
 * Naps never become a main sleep.
 */
fun selectMainSleeps(nights: List<Night>): List<Night> = nights
    .filter { (it.inBedHours ?: 0.0) >= MAIN_SLEEP_MIN_IN_BED_HOURS }
    .groupBy { it.wakeDate }
    .map { (_, sameDay) -> sameDay.maxBy { it.inBedHours ?: 0.0 } }
    .sortedBy { it.wakeDate }
