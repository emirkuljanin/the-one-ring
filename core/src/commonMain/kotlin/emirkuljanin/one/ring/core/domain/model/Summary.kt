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
) {
    /** One main sleep per wake date, oldest first (docs/scores.md → Main sleep). */
    val mainSleeps: List<Night> by lazy { selectMainSleeps(nights) }

    /** The newest main sleep, the "last night" of every screen. */
    val lastNight: Night? get() = mainSleeps.lastOrNull()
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
)

/** Main sleep = in bed for at least 3 hours; it's upstream's MIN_BASELINE_SLEEP_DS. */
const val MAIN_SLEEP_MIN_IN_BED_HOURS: Double = 3.0

/**
 * For each wake date, the longest night with at least [MAIN_SLEEP_MIN_IN_BED_HOURS] in bed.
 * Naps never become a main sleep.
 */
fun selectMainSleeps(nights: List<Night>): List<Night> =
    nights
        .filter { (it.inBedHours ?: 0.0) >= MAIN_SLEEP_MIN_IN_BED_HOURS }
        .groupBy { it.wakeDate }
        .map { (_, sameDay) -> sameDay.maxBy { it.inBedHours ?: 0.0 } }
        .sortedBy { it.wakeDate }
