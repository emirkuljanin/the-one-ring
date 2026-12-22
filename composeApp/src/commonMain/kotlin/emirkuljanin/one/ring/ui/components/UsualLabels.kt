package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.trends.MIN_NIGHTS
import emirkuljanin.one.ring.core.domain.trends.NightMetric
import emirkuljanin.one.ring.core.domain.trends.TrendPoint
import emirkuljanin.one.ring.core.domain.trends.nightlyTrend
import kotlin.math.abs
import kotlin.math.roundToInt

// Wording for a nightly value next to what's usual for the user. No judgement: "+2 bpm", never "too high".

/** "52 bpm" and "+2 bpm vs usual". */
data class UsualComparison(
    val value: String,
    val comparison: String,
)

internal val NightMetric.unit: String
    get() = when (this) {
        NightMetric.RestingHr -> "bpm"
        NightMetric.Hrv -> "ms"
        NightMetric.Spo2 -> "%"
    }

internal fun NightMetric.label(value: Double?): String = value?.let { "${it.roundToInt()} $unit" } ?: DASH

/** The newest of [mainSleeps] against the nights before it. */
internal fun newestPoint(mainSleeps: List<Night>, metric: NightMetric): TrendPoint =
    nightlyTrend(mainSleeps, metric, mainSleeps.last().wakeDate, nights = 1).single()

internal fun TrendPoint.compare(metric: NightMetric): UsualComparison {
    val difference = vsUsual
    // The size is rounded, not the signed value: +0.5 and −0.5 must read the same.
    val size = abs(difference ?: 0.0).roundToInt()
    val comparison = when {
        value == null -> "Not measured"
        difference == null -> "Not enough nights yet ($earlierNights/$MIN_NIGHTS)"
        size == 0 -> "Same as usual"
        else -> "${if (difference > 0) "+" else "−"}$size ${metric.unit} vs usual"
    }
    return UsualComparison(metric.label(value), comparison)
}

/** The newest night's SpO2. Without a value it says whether the ring still measures SpO2. */
internal fun Summary.spo2Comparison(): UsualComparison {
    val comparison = newestPoint(mainSleeps, NightMetric.Spo2).compare(NightMetric.Spo2)
    val stopped = mainSleeps.last().spo2Percent == null && spo2MeasurementOn == false
    return if (stopped) comparison.copy(comparison = "Not measured lately") else comparison
}
