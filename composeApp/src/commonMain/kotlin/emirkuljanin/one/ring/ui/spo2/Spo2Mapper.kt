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
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

internal const val NOT_MEASURED_LATELY = "Your ring hasn't measured SpO2 lately. It may be switched off."

/** The curve's axis always covers these, so a quiet night looks quiet and nights are comparable. */
private val usualRange = listOf(90f, 100f)

/** [this] must have a main sleep. */
internal fun Summary.toSpo2Content(today: LocalDate, timeZone: TimeZone): Spo2UiState.Content {
    val newest = mainSleeps.last()
    val latest = spo2Comparison()
    val curve = newest.curve(timeZone)
    return Spo2UiState.Content(
        night = nightTitle(newest.wakeDate, today),
        average = latest.value,
        comparison = if (newest.spo2Percent == null) "Not measured" else "Average · ${latest.comparison}",
        curve = curve,
        curveNote = when {
            curve != null -> null
            spo2MeasurementOn == false -> NOT_MEASURED_LATELY
            else -> "No SpO2 curve for this night"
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
        description = "SpO2 from ${clockLabel(start, timeZone)} to ${clockLabel(end, timeZone)}: " +
            "between ${NightMetric.Spo2.label(values.min())} and ${NightMetric.Spo2.label(values.max())}",
    )
}
