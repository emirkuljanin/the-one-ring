package emirkuljanin.one.ring.ui.heart

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import emirkuljanin.one.ring.ui.charts.BAND_ALPHA
import emirkuljanin.one.ring.ui.charts.LineWithBandChart
import emirkuljanin.one.ring.ui.charts.RangeBarsChart
import emirkuljanin.one.ring.ui.components.ChartCard
import emirkuljanin.one.ring.ui.components.ChartTitle
import emirkuljanin.one.ring.ui.components.LegendItem
import emirkuljanin.one.ring.ui.components.ScreenTitle
import emirkuljanin.one.ring.ui.theme.SeriesColor

/** Stateful entry: collects the ViewModel's state and forwards events. */
@Composable
fun HeartScreen(viewModel: HeartViewModel, isDemo: Boolean) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    HeartContent(state, isDemo, onRetry = viewModel::retry)
}

/** Stateless content: previewable from [HeartPreviewData]. */
@Composable
fun HeartContent(state: HeartUiState, isDemo: Boolean, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle("Heart", isDemo)
        when (state) {
            HeartUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))

            is HeartUiState.Empty -> Text(state.message, style = MaterialTheme.typography.bodyLarge)

            is HeartUiState.Error -> {
                Text(state.message, color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry) { Text("Retry") }
            }

            is HeartUiState.Content -> {
                MetricCard("Resting heart rate", "Lowest heart rate of the night, in bpm", state.night, state.restingHr)
                MetricCard("Heart rate variability", "Nightly average (RMSSD), in ms", state.night, state.hrv)
                TodayCard(state.today)
            }
        }
    }
}

@Composable
private fun MetricCard(title: String, subtitle: String, night: String, trend: MetricTrend) = ChartCard {
    ChartTitle(title, subtitle)
    Column {
        Text(trend.latest.value, style = MaterialTheme.typography.displaySmall)
        Text("$night · ${trend.latest.comparison}", style = MaterialTheme.typography.bodyMedium)
    }
    if (trend.chart == null) {
        Text("No values in the last 30 nights", style = MaterialTheme.typography.bodyMedium)
    } else {
        LineWithBandChart(trend.chart)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendItem("Each night") { Mark(alpha = 1f) }
            if (trend.hasBand) LegendItem("Your usual range") { Mark(BAND_ALPHA) }
        }
    }
}

@Composable
private fun Mark(alpha: Float) =
    Box(Modifier.size(12.dp).background(SeriesColor.copy(alpha = alpha), RoundedCornerShape(3.dp)))

@Composable
private fun TodayCard(today: TodayByHour) = ChartCard {
    ChartTitle("Today by the hour", "Heart rate in bpm. The line in each bar is the middle value")
    today.chart?.let { RangeBarsChart(it) }
    today.note?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
}
