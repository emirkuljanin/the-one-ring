package emirkuljanin.one.ring.ui.sleep

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.trends.MIN_EARLIER
import emirkuljanin.one.ring.core.domain.trends.NightMetric
import emirkuljanin.one.ring.core.domain.trends.TrendPoint
import emirkuljanin.one.ring.core.domain.trends.newestNight
import emirkuljanin.one.ring.core.domain.trends.nightlyTrend
import emirkuljanin.one.ring.ui.charts.BandPoint
import emirkuljanin.one.ring.ui.charts.LineModel
import emirkuljanin.one.ring.ui.charts.ValueAxis
import emirkuljanin.one.ring.ui.components.ChartCard
import emirkuljanin.one.ring.ui.components.ChartTitle
import emirkuljanin.one.ring.ui.components.DASH
import emirkuljanin.one.ring.ui.components.METRIC_TREND_NIGHTS
import emirkuljanin.one.ring.ui.components.MetricTrend
import emirkuljanin.one.ring.ui.components.Span
import emirkuljanin.one.ring.ui.components.TrendChart
import emirkuljanin.one.ring.ui.components.UsualComparison
import emirkuljanin.one.ring.ui.components.nightTitle
import emirkuljanin.one.ring.ui.components.notEnoughLabel
import emirkuljanin.one.ring.ui.components.signedTenths
import emirkuljanin.one.ring.ui.components.toTenths
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.metric_skin_temperature
import emirkuljanin.one.ring.ui.resources.not_measured
import emirkuljanin.one.ring.ui.resources.temperature_chart_starts
import emirkuljanin.one.ring.ui.resources.temperature_description
import emirkuljanin.one.ring.ui.resources.temperature_subtitle
import emirkuljanin.one.ring.ui.resources.temperature_vs_usual
import emirkuljanin.one.ring.ui.resources.trend_no_values
import emirkuljanin.one.ring.ui.resources.unit_celsius
import emirkuljanin.one.ring.ui.resources.vs_usual_same
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.asString
import emirkuljanin.one.ring.ui.text.joined
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/** The axis always covers half a degree both ways, so ordinary nights look ordinary. */
private val quietRange = listOf(-5f, 5f)

/** Skin temperature, only as the difference from the user's usual. The value itself is never shown (docs/scores.md). */
data class TemperatureTrend(
    /** The picked night, as in the picker. */
    val night: UiText,
    val trend: MetricTrend,
)

/** @param upToPicked the main sleeps up to and including the picked night. The chart shows all [mainSleeps]. */
internal fun temperatureTrend(mainSleeps: List<Night>, upToPicked: List<Night>, today: LocalDate): TemperatureTrend {
    val nights = nightlyTrend(mainSleeps, NightMetric.SkinTemperature, today, METRIC_TREND_NIGHTS)
    val picked = upToPicked.last().wakeDate
    val chart = if (nights.all { it.vsUsual == null }) null else chart(nights, picked)
    return TemperatureTrend(
        night = nightTitle(picked, today),
        trend = MetricTrend(
            latest = newestNight(upToPicked, NightMetric.SkinTemperature)
                .differenceOnly(isNewest = upToPicked.size == mainSleeps.size),
            chart = chart,
            note = when {
                chart != null -> null
                nights.all { it.value == null } -> uiText(Res.string.trend_no_values, METRIC_TREND_NIGHTS)
                else -> uiText(Res.string.temperature_chart_starts, MIN_EARLIER + 1)
            },
            hasBand = chart != null,
        ),
    )
}

/**
 * In tenths of a degree, because the gridlines are whole numbers. The dots aren't rounded: a rounded one could
 * leave the usual range it's really in.
 */
private fun chart(nights: List<TrendPoint>, picked: LocalDate): LineModel {
    val points = nights.map { night ->
        BandPoint(
            label = "${night.date.day}",
            value = night.vsUsual?.let { (it * TENTHS).toFloat() },
            band = night.baseline?.let { (it.halfWidth * TENTHS).toFloat() }?.let { -it..it },
        )
    }
    val bands = points.mapNotNull { it.band }.flatMap { listOf(it.start, it.endInclusive) }
    val differences = nights.mapNotNull { it.vsUsual?.toTenths() }
    return LineModel(
        points = points,
        axis = ValueAxis.around(points.mapNotNull { it.value } + bands + quietRange).copy(label = ::signedTenths),
        selected = nights.indexOfFirst { it.date == picked }.takeIf { it >= 0 },
        description = uiText(
            Res.string.temperature_description,
            METRIC_TREND_NIGHTS,
            differences.size,
            signedTenths(differences.min()),
            signedTenths(differences.max()),
        ),
    )
}

private fun TrendPoint.differenceOnly(isNewest: Boolean): UsualComparison {
    val difference = vsUsual?.toTenths()
    return when {
        value == null -> UsualComparison(DASH, uiText(Res.string.not_measured))
        difference == null -> UsualComparison(DASH, notEnoughLabel(Span.Night, earlier, isNewest))
        difference == 0 -> UsualComparison(celsius(0), uiText(Res.string.vs_usual_same))
        else -> UsualComparison(celsius(difference), uiText(Res.string.temperature_vs_usual))
    }
}

private fun celsius(tenths: Int) = uiText(Res.string.unit_celsius, signedTenths(tenths))

private const val TENTHS = 10

@Composable
internal fun TemperatureCard(temperature: TemperatureTrend) = ChartCard {
    val trend = temperature.trend
    ChartTitle(stringResource(Res.string.metric_skin_temperature), stringResource(Res.string.temperature_subtitle))
    Column {
        Text(trend.latest.value.asString(), style = MaterialTheme.typography.displaySmall)
        Text(
            listOf(temperature.night, trend.latest.comparison).joined(" · ").asString(),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    TrendChart(trend)
}
