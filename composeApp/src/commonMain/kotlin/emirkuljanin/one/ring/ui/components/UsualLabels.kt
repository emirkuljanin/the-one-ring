package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.trends.MIN_EARLIER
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

internal fun NightMetric.label(value: Double?): String = value?.let(::text) ?: DASH

/** With its unit. For values from 0. */
internal fun NightMetric.text(value: Double): String = when (this) {
    NightMetric.RestingHr -> "${value.roundToInt()} bpm"
    NightMetric.Hrv -> "${value.roundToInt()} ms"
    NightMetric.Spo2, NightMetric.Efficiency -> percentLabel(value)
    NightMetric.SkinTemperature -> "${tenths(value)} °C"
    NightMetric.BreathingRate -> "${tenths(value)} a minute"
    NightMetric.DeepSleep, NightMetric.RemSleep -> shortMinutesLabel(value)
}

private fun tenths(value: Double): String = unsignedTenths(value.toTenths())

private fun unsignedTenths(tenths: Int) = "${tenths / TENTHS}.${tenths % TENTHS}"

/** Rounded to whole tenths. Only the size is rounded, so +0.05 and −0.05 are equally far from 0. */
internal fun Double.toTenths(): Int {
    // Over hundredths: half a tenth is often a hair less in floating point, and must still round up.
    val size = ((abs(this) * HUNDREDTHS).roundToInt() + HALF_A_TENTH) / TENTHS
    return if (this < 0) -size else size
}

/** "+0.2", "0.0" or "−0.2" for 2, 0 or −2 tenths. */
internal fun signedTenths(tenths: Int): String {
    val sign = if (tenths > 0) {
        "+"
    } else if (tenths < 0) {
        "−"
    } else {
        ""
    }
    return sign + unsignedTenths(abs(tenths))
}

internal fun TrendPoint.compare(metric: NightMetric): UsualComparison {
    val difference = vsUsual
    val comparison = when {
        value == null -> "Not measured"
        difference == null -> notEnoughLabel("nights", earlier)
        else -> vsUsualLabel(difference, metric::text)
    }
    return UsualComparison(metric.label(value), comparison)
}

/** "Not enough nights yet (3/5)". An older night or day never gets more before it, so "yet" is only for the newest. */
internal fun notEnoughLabel(plural: String, earlier: Int, isNewest: Boolean = true): String =
    "Not enough $plural ${if (isNewest) "yet" else "before it"} ($earlier/$MIN_EARLIER)"

/** "+2 bpm vs usual". The size is rounded, not the signed value: +0.5 and −0.5 must read the same. */
internal fun vsUsualLabel(difference: Double, text: (Double) -> String): String {
    val size = text(abs(difference))
    return if (size == text(0.0)) "Same as usual" else "${if (difference > 0) "+" else "−"}$size vs usual"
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
