package emirkuljanin.one.ring.ui.spo2

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import emirkuljanin.one.ring.ui.charts.OvernightCurveChart
import emirkuljanin.one.ring.ui.components.ChartCard
import emirkuljanin.one.ring.ui.components.ChartTitle
import emirkuljanin.one.ring.ui.components.ScreenTitle
import emirkuljanin.one.ring.ui.components.TrendChart

/** Stateful entry: collects the ViewModel's state and forwards events. */
@Composable
fun Spo2Screen(viewModel: Spo2ViewModel, isDemo: Boolean) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Spo2Content(state, isDemo, onRetry = viewModel::retry)
}

/** Stateless content: previewable from [Spo2PreviewData]. */
@Composable
fun Spo2Content(state: Spo2UiState, isDemo: Boolean, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle("SpO2", isDemo)
        when (state) {
            Spo2UiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))

            is Spo2UiState.Empty -> Text(state.message, style = MaterialTheme.typography.bodyLarge)

            is Spo2UiState.Error -> {
                Text(state.message, color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry) { Text("Retry") }
            }

            is Spo2UiState.Content -> {
                NightCard(state)
                ChartCard {
                    ChartTitle("Last 30 nights", "Average of each night, in %")
                    TrendChart(state.trend)
                }
            }
        }
    }
}

@Composable
private fun NightCard(night: Spo2UiState.Content) = ChartCard {
    ChartTitle(night.night, "Blood oxygen while you slept, in %")
    Column {
        Text(night.average, style = MaterialTheme.typography.displaySmall)
        Text(night.comparison, style = MaterialTheme.typography.bodyMedium)
    }
    night.curve?.let { OvernightCurveChart(it) }
    night.curveNote?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
}
