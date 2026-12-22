package emirkuljanin.one.ring.core.domain.trends

import emirkuljanin.one.ring.core.domain.model.Night
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlin.math.abs

/** What's usual for the user: [median] ± [halfWidth] (docs/scores.md → Trends). */
data class Baseline(
    val median: Double,
    val halfWidth: Double,
)

/**
 * One wake date of a trend. [value] is `null` when it wasn't measured, [baseline] when fewer than [MIN_NIGHTS]
 * of the nights before it were: [earlierNights] counts those.
 */
data class TrendPoint(
    val wakeDate: LocalDate,
    val value: Double?,
    val baseline: Baseline?,
    val earlierNights: Int,
) {
    /** "vs usual": the value minus the baseline. */
    val vsUsual: Double? get() = if (value != null && baseline != null) value - baseline.median else null
}

/**
 * A nightly value with a trend. [minHalfWidth] keeps the band open when every night has the same value.
 * [max] is the highest value that can exist, so a band never shows more.
 */
enum class NightMetric(
    val minHalfWidth: Double,
    val of: (Night) -> Double?,
    val max: Double = Double.MAX_VALUE,
) {
    RestingHr(minHalfWidth = 1.0, of = Night::restingHrBpm),
    Hrv(minHalfWidth = 3.0, of = Night::hrvRmssdMs),
    Spo2(minHalfWidth = 1.0, of = Night::spo2Percent, max = 100.0),
    SkinTemperature(minHalfWidth = 0.1, of = Night::skinTemperatureC),
    BreathingRate(minHalfWidth = 0.5, of = Night::breathsPerMin),
    Efficiency(minHalfWidth = 2.0, of = Night::efficiencyPct, max = 100.0),
    DeepSleep(minHalfWidth = 10.0, of = Night::deepSleepMin),
    RemSleep(minHalfWidth = 10.0, of = Night::remSleepMin),
}

/** The last [nights] wake dates up to [today], each with the baseline of the nights before it. */
fun nightlyTrend(mainSleeps: List<Night>, metric: NightMetric, today: LocalDate, nights: Int): List<TrendPoint> {
    val valid = mainSleeps.mapNotNull { night -> metric.of(night)?.let { night.wakeDate to it } }.sortedBy { it.first }
    return nightWindow(mainSleeps, today, nights).map { slot ->
        // From earlier nights only, so a night is never compared with itself.
        val oldest = slot.wakeDate.minus(DatePeriod(days = FALLBACK_NIGHTS))
        val prior = valid.filter { (day, _) -> day < slot.wakeDate && day >= oldest }
        val baseline = baselineFrom(prior, slot.wakeDate, metric.minHalfWidth)
        TrendPoint(slot.wakeDate, slot.night?.let(metric.of), baseline, prior.size)
    }
}

/** The newest of [mainSleeps] against the nights before it. There must be one. */
fun newestNight(mainSleeps: List<Night>, metric: NightMetric): TrendPoint =
    nightlyTrend(mainSleeps, metric, mainSleeps.last().wakeDate, nights = 1).single()

private fun baselineFrom(prior: List<Pair<LocalDate, Double>>, date: LocalDate, minHalfWidth: Double): Baseline? {
    val recent = prior.count { (day, _) -> day >= date.minus(DatePeriod(days = BASELINE_NIGHTS)) }
    val used = (if (recent >= MIN_NIGHTS) prior.takeLast(BASELINE_NIGHTS) else prior).map { it.second }
    if (used.size < MIN_NIGHTS) return null
    val median = median(used)
    return Baseline(median, maxOf(MAD_TO_SIGMA * median(used.map { abs(it - median) }), minHalfWidth))
}

internal fun median(values: List<Double>): Double {
    val sorted = values.sorted()
    val middle = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
}

/** Fewer earlier nights than this give no baseline. */
const val MIN_NIGHTS: Int = 5
private const val BASELINE_NIGHTS = 14
private const val FALLBACK_NIGHTS = 60

/** Makes the median absolute deviation comparable to a standard deviation. */
private const val MAD_TO_SIGMA = 1.4826
