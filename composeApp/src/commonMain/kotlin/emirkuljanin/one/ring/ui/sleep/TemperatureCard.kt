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
import emirkuljanin.one.ring.ui.components.MetricTrend
import emirkuljanin.one.ring.ui.components.TREND_NIGHTS
import emirkuljanin.one.ring.ui.components.TrendChart
import emirkuljanin.one.ring.ui.components.UsualComparison
import emirkuljanin.one.ring.ui.components.nightTitle
import emirkuljanin.one.ring.ui.components.signedTenths
import emirkuljanin.one.ring.ui.components.toTenths
import kotlinx.datetime.LocalDate

/** The axis always covers half a degree both ways, so ordinary nights look ordinary. */
private val quietRange = listOf(-5f, 5f)

/** Skin temperature, only as the difference from the user's usual. The value itself is never shown (docs/scores.md). */
data class TemperatureTrend(
    /** The picked night, as in the picker. */
    val night: String,
    val trend: MetricTrend,
)

/** @param upToPicked the main sleeps up to and including the picked night. The chart shows all [mainSleeps]. */
internal fun temperatureTrend(mainSleeps: List<Night>, upToPicked: List<Night>, today: LocalDate): TemperatureTrend {
    val nights = nightlyTrend(mainSleeps, NightMetric.SkinTemperature, today, TREND_NIGHTS)
    val differences = nights.mapNotNull { it.vsUsual?.toTenths() }
    val chart = if (differences.isEmpty()) null else chart(nights, differences)
    return TemperatureTrend(
        night = nightTitle(upToPicked.last().wakeDate, today),
        trend = MetricTrend(
            latest = newestNight(upToPicked, NightMetric.SkinTemperature)
                .differenceOnly(isNewest = upToPicked.size == mainSleeps.size),
            chart = chart,
            note = when {
                chart != null -> null
                nights.all { it.value == null } -> "No values in the last $TREND_NIGHTS nights"
                else -> "The chart starts after $MIN_EARLIER nights with a value"
            },
            hasBand = chart != null,
        ),
    )
}

/** In tenths of a degree, because the gridlines are whole numbers. */
private fun chart(nights: List<TrendPoint>, differences: List<Int>): LineModel {
    val points = nights.map { night ->
        BandPoint(
            label = "${night.date.day}",
            value = night.vsUsual?.toTenths()?.toFloat(),
            band = night.baseline?.let { (it.halfWidth * TENTHS).toFloat() }?.let { -it..it },
        )
    }
    val bands = points.mapNotNull { it.band }.flatMap { listOf(it.start, it.endInclusive) }
    return LineModel(
        points = points,
        axis = ValueAxis.around(differences.map { it.toFloat() } + bands + quietRange).copy(label = ::signedTenths),
        description = "Skin temperature in the last $TREND_NIGHTS nights: ${differences.size} compared with your " +
            "usual, from ${signedTenths(differences.min())} to ${signedTenths(differences.max())} °C",
    )
}

/** An older night never gets more nights before it, so "yet" is only for the newest. */
private fun TrendPoint.differenceOnly(isNewest: Boolean): UsualComparison {
    val difference = vsUsual?.toTenths()
    return when {
        value == null -> UsualComparison(DASH, "Not measured")

        difference == null ->
            UsualComparison(DASH, "Not enough nights ${if (isNewest) "yet" else "before it"} ($earlier/$MIN_EARLIER)")

        difference == 0 -> UsualComparison("0.0 °C", "Same as usual")

        else -> UsualComparison("${signedTenths(difference)} °C", "vs usual")
    }
}

private const val TENTHS = 10

@Composable
internal fun TemperatureCard(temperature: TemperatureTrend) = ChartCard {
    val trend = temperature.trend
    ChartTitle("Skin temperature", "Difference from your usual, in °C")
    Column {
        Text(trend.latest.value, style = MaterialTheme.typography.displaySmall)
        Text("${temperature.night} · ${trend.latest.comparison}", style = MaterialTheme.typography.bodyMedium)
    }
    TrendChart(trend)
}
