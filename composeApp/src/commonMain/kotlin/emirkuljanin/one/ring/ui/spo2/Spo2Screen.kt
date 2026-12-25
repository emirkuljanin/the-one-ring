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
import emirkuljanin.one.ring.ui.charts.TimeCurveChart
import emirkuljanin.one.ring.ui.components.ChartCard
import emirkuljanin.one.ring.ui.components.ChartTitle
import emirkuljanin.one.ring.ui.components.METRIC_TREND_NIGHTS
import emirkuljanin.one.ring.ui.components.ScreenTitle
import emirkuljanin.one.ring.ui.components.TrendChart
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.metric_spo2
import emirkuljanin.one.ring.ui.resources.retry
import emirkuljanin.one.ring.ui.resources.spo2_night_subtitle
import emirkuljanin.one.ring.ui.resources.spo2_trend_subtitle
import emirkuljanin.one.ring.ui.resources.spo2_trend_title
import emirkuljanin.one.ring.ui.shell.clearOfTabBar
import emirkuljanin.one.ring.ui.text.asString
import org.jetbrains.compose.resources.stringResource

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
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).clearOfTabBar().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle(stringResource(Res.string.metric_spo2), isDemo)
        when (state) {
            Spo2UiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))

            is Spo2UiState.Empty -> Text(state.message.asString(), style = MaterialTheme.typography.bodyLarge)

            is Spo2UiState.Error -> {
                Text(state.message.asString(), color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
            }

            is Spo2UiState.Content -> {
                NightCard(state)
                ChartCard {
                    ChartTitle(
                        stringResource(Res.string.spo2_trend_title, METRIC_TREND_NIGHTS),
                        stringResource(Res.string.spo2_trend_subtitle),
                    )
                    TrendChart(state.trend)
                }
            }
        }
    }
}

@Composable
private fun NightCard(night: Spo2UiState.Content) = ChartCard {
    ChartTitle(night.night.asString(), stringResource(Res.string.spo2_night_subtitle))
    Column {
        Text(night.average.asString(), style = MaterialTheme.typography.displaySmall)
        Text(night.comparison.asString(), style = MaterialTheme.typography.bodyMedium)
    }
    night.curve?.let { TimeCurveChart(it) }
    night.curveNote?.let { Text(it.asString(), style = MaterialTheme.typography.bodyMedium) }
}
