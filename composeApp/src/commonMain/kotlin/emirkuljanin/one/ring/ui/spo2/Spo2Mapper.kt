package emirkuljanin.one.ring.ui.spo2

import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.model.stretches
import emirkuljanin.one.ring.core.domain.trends.NightMetric
import emirkuljanin.one.ring.ui.charts.CurveModel
import emirkuljanin.one.ring.ui.charts.CurvePoint
import emirkuljanin.one.ring.ui.charts.ValueAxis
import emirkuljanin.one.ring.ui.components.clockLabel
import emirkuljanin.one.ring.ui.components.fractionOf
import emirkuljanin.one.ring.ui.components.hourTicks
import emirkuljanin.one.ring.ui.components.label
import emirkuljanin.one.ring.ui.components.metricTrend
import emirkuljanin.one.ring.ui.components.nightTitle
import emirkuljanin.one.ring.ui.components.spo2Comparison
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.not_measured
import emirkuljanin.one.ring.ui.resources.spo2_average
import emirkuljanin.one.ring.ui.resources.spo2_curve_description
import emirkuljanin.one.ring.ui.resources.spo2_no_curve
import emirkuljanin.one.ring.ui.resources.spo2_no_values_lately
import emirkuljanin.one.ring.ui.resources.spo2_not_measured_lately
import emirkuljanin.one.ring.ui.resources.spo2_switched_off
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

internal val NOT_MEASURED_LATELY = uiText(Res.string.spo2_not_measured_lately)
internal val SWITCHED_OFF = uiText(Res.string.spo2_switched_off)
internal val NO_VALUES_LATELY = uiText(Res.string.spo2_no_values_lately)

/** The curve's axis always covers these, so a quiet night looks quiet and nights are comparable. */
private val usualRange = listOf(90f, 100f)

/**
 * [this] must have a main sleep.
 * @param ringMeasures the ring's own setting, or null when it hasn't said. The summary only knows whether there were
 *   values lately.
 */
internal fun Summary.toSpo2Content(
    today: LocalDate,
    timeZone: TimeZone,
    ringMeasures: Boolean? = null,
): Spo2UiState.Content {
    val newest = mainSleeps.last()
    val latest = spo2Comparison()
    val curve = newest.curve(timeZone)
    return Spo2UiState.Content(
        night = nightTitle(newest.wakeDate, today),
        average = latest.value,
        comparison = if (newest.spo2Percent == null) {
            uiText(Res.string.not_measured)
        } else {
            uiText(Res.string.spo2_average, latest.comparison)
        },
        curve = curve,
        curveNote = when {
            curve != null -> null
            ringMeasures == false -> SWITCHED_OFF
            spo2MeasurementOn == false -> if (ringMeasures == true) NO_VALUES_LATELY else NOT_MEASURED_LATELY
            else -> uiText(Res.string.spo2_no_curve)
        },
        trend = metricTrend(mainSleeps, NightMetric.Spo2, today),
    )
}

private fun Night.curve(timeZone: TimeZone): CurveModel? {
    if (spo2Curve.isEmpty()) return null
    val start = startUnixS ?: spo2Curve.first().unixS
    val end = (endUnixS ?: spo2Curve.last().unixS).coerceAtLeast(start + 1)
    val values = spo2Curve.map { it.value }
    return CurveModel(
        stretches = spo2Curve.stretches().map { stretch ->
            stretch.map { CurvePoint((it.unixS - start).fractionOf(end - start).coerceIn(0f, 1f), it.value.toFloat()) }
        },
        axis = ValueAxis.around(values.map { it.toFloat() } + usualRange),
        ticks = hourTicks(start, end, timeZone),
        description = uiText(
            Res.string.spo2_curve_description,
            clockLabel(start, timeZone),
            clockLabel(end, timeZone),
            NightMetric.Spo2.label(values.min()),
            NightMetric.Spo2.label(values.max()),
        ),
    )
}
