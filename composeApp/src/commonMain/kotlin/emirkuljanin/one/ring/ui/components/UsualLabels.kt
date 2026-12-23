package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.trends.MIN_EARLIER
import emirkuljanin.one.ring.core.domain.trends.NightMetric
import emirkuljanin.one.ring.core.domain.trends.TrendPoint
import emirkuljanin.one.ring.core.domain.trends.newestNight
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.not_enough_days_before
import emirkuljanin.one.ring.ui.resources.not_enough_days_yet
import emirkuljanin.one.ring.ui.resources.not_enough_nights_before
import emirkuljanin.one.ring.ui.resources.not_enough_nights_yet
import emirkuljanin.one.ring.ui.resources.not_measured
import emirkuljanin.one.ring.ui.resources.not_measured_lately
import emirkuljanin.one.ring.ui.resources.number_decimal
import emirkuljanin.one.ring.ui.resources.unit_a_minute
import emirkuljanin.one.ring.ui.resources.unit_bpm
import emirkuljanin.one.ring.ui.resources.unit_celsius
import emirkuljanin.one.ring.ui.resources.unit_ms
import emirkuljanin.one.ring.ui.resources.vs_usual_less
import emirkuljanin.one.ring.ui.resources.vs_usual_more
import emirkuljanin.one.ring.ui.resources.vs_usual_same
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.asUiText
import emirkuljanin.one.ring.ui.text.joined
import emirkuljanin.one.ring.ui.text.uiText
import kotlin.math.abs
import kotlin.math.roundToInt

// Wording for a nightly value next to what's usual for the user. No judgement: "+2 bpm", never "too high".

/** "52 bpm" and "+2 bpm vs usual". */
data class UsualComparison(
    val value: UiText,
    val comparison: UiText,
)

internal fun NightMetric.label(value: Double?): UiText = value?.let(::text) ?: DASH

/** With its unit. For values from 0. */
internal fun NightMetric.text(value: Double): UiText = when (this) {
    NightMetric.RestingHr -> uiText(Res.string.unit_bpm, value.roundToInt())
    NightMetric.Hrv -> uiText(Res.string.unit_ms, value.roundToInt())
    NightMetric.Spo2, NightMetric.Efficiency -> percentLabel(value)
    NightMetric.SkinTemperature -> uiText(Res.string.unit_celsius, tenthsLabel(value.toTenths()))
    NightMetric.BreathingRate -> uiText(Res.string.unit_a_minute, tenthsLabel(value.toTenths()))
    NightMetric.DeepSleep, NightMetric.RemSleep -> shortMinutesLabel(value)
}

/** "6.2" or "6,2" for 62. From 0. */
internal fun tenthsLabel(tenths: Int): UiText = uiText(Res.string.number_decimal, tenths / TENTHS, tenths % TENTHS)

/** Rounded to whole tenths. Only the size is rounded, so +0.05 and −0.05 are equally far from 0. */
internal fun Double.toTenths(): Int {
    // Over hundredths: half a tenth is often a hair less in floating point, and must still round up.
    val size = ((abs(this) * HUNDREDTHS).roundToInt() + HALF_A_TENTH) / TENTHS
    return if (this < 0) -size else size
}

/** "+0.2", "0.0" or "−0.2" for 2, 0 or −2 tenths. */
internal fun signedTenths(tenths: Int): UiText {
    val sign = if (tenths > 0) {
        "+"
    } else if (tenths < 0) {
        "−"
    } else {
        ""
    }
    return listOf(sign.asUiText(), tenthsLabel(abs(tenths))).joined("")
}

internal fun TrendPoint.compare(metric: NightMetric): UsualComparison {
    val difference = vsUsual
    val comparison = when {
        value == null -> uiText(Res.string.not_measured)
        difference == null -> notEnoughLabel(Span.Night, earlier)
        else -> vsUsualLabel(difference, metric::text)
    }
    return UsualComparison(metric.label(value), comparison)
}

/** "Not enough nights yet (3/5)". An older night or day never gets more before it, so "yet" is only for the newest. */
internal fun notEnoughLabel(span: Span, earlier: Int, isNewest: Boolean = true): UiText {
    val sentence = when (span) {
        Span.Night -> if (isNewest) Res.string.not_enough_nights_yet else Res.string.not_enough_nights_before
        Span.Day -> if (isNewest) Res.string.not_enough_days_yet else Res.string.not_enough_days_before
    }
    return uiText(sentence, earlier, MIN_EARLIER)
}

/** "+2 bpm vs usual". The size is rounded, not the signed value: +0.5 and −0.5 must read the same. */
internal fun vsUsualLabel(difference: Double, text: (Double) -> UiText): UiText {
    val size = text(abs(difference))
    return when {
        size == text(0.0) -> uiText(Res.string.vs_usual_same)
        difference > 0 -> uiText(Res.string.vs_usual_more, size)
        else -> uiText(Res.string.vs_usual_less, size)
    }
}

/** The newest night's SpO2. Without a value it says whether the ring still measures SpO2. */
internal fun Summary.spo2Comparison(): UsualComparison {
    val comparison = newestNight(mainSleeps, NightMetric.Spo2).compare(NightMetric.Spo2)
    val stopped = mainSleeps.last().spo2Percent == null && spo2MeasurementOn == false
    return if (stopped) comparison.copy(comparison = uiText(Res.string.not_measured_lately)) else comparison
}

private const val TENTHS = 10
private const val HUNDREDTHS = 100
private const val HALF_A_TENTH = 5
