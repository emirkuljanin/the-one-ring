package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.trends.MIN_NIGHTS
import emirkuljanin.one.ring.core.domain.trends.NightMetric
import emirkuljanin.one.ring.core.domain.trends.TrendPoint
import emirkuljanin.one.ring.core.domain.trends.newestNight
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
        NightMetric.SkinTemperature -> "°C"
        NightMetric.BreathingRate -> "a minute"
    }

/** These two are measured in tenths, and differ by no more than a few of them. */
private val NightMetric.isInTenths: Boolean
    get() = this == NightMetric.SkinTemperature || this == NightMetric.BreathingRate

internal fun NightMetric.label(value: Double?): String = value?.let { "${number(it)} $unit" } ?: DASH

/** For values from 0. */
private fun NightMetric.number(value: Double): String {
    if (!isInTenths) return value.roundToInt().toString()
    // Over hundredths: half a tenth is often a hair less in floating point, and must still round up.
    val tenths = ((value * HUNDREDTHS).roundToInt() + HALF_A_TENTH) / TENTHS
    return "${tenths / TENTHS}.${tenths % TENTHS}"
}

internal fun TrendPoint.compare(metric: NightMetric): UsualComparison {
    val difference = vsUsual
    // The size is rounded, not the signed value: +0.5 and −0.5 must read the same.
    val size = metric.number(abs(difference ?: 0.0))
    val comparison = when {
        value == null -> "Not measured"
        difference == null -> "Not enough nights yet ($earlierNights/$MIN_NIGHTS)"
        size == metric.number(0.0) -> "Same as usual"
        else -> "${if (difference > 0) "+" else "−"}$size ${metric.unit} vs usual"
    }
    return UsualComparison(metric.label(value), comparison)
}

/** The newest night's SpO2. Without a value it says whether the ring still measures SpO2. */
internal fun Summary.spo2Comparison(): UsualComparison {
    val comparison = newestNight(mainSleeps, NightMetric.Spo2).compare(NightMetric.Spo2)
    val stopped = mainSleeps.last().spo2Percent == null && spo2MeasurementOn == false
    return if (stopped) comparison.copy(comparison = "Not measured lately") else comparison
}

private const val TENTHS = 10
private const val HUNDREDTHS = 100
private const val HALF_A_TENTH = 5
