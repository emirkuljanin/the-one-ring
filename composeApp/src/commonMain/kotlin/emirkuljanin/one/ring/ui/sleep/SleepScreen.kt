package emirkuljanin.one.ring.ui.sleep

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import emirkuljanin.one.ring.ui.charts.HypnogramChart
import emirkuljanin.one.ring.ui.charts.label
import emirkuljanin.one.ring.ui.components.ChartCard
import emirkuljanin.one.ring.ui.components.DayPickerRow
import emirkuljanin.one.ring.ui.components.Metric
import emirkuljanin.one.ring.ui.components.Score
import emirkuljanin.one.ring.ui.components.ScreenTitle
import emirkuljanin.one.ring.ui.components.Span
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.retry
import emirkuljanin.one.ring.ui.resources.sleep_bedtime
import emirkuljanin.one.ring.ui.resources.sleep_wake_time
import emirkuljanin.one.ring.ui.resources.tab_sleep
import emirkuljanin.one.ring.ui.resources.today_night_summary
import emirkuljanin.one.ring.ui.shell.clearOfTabBar
import emirkuljanin.one.ring.ui.text.asString
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/** Stateful entry: collects the ViewModel's state and forwards events. */
@Composable
fun SleepScreen(viewModel: SleepViewModel, isDemo: Boolean) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SleepContent(state, isDemo, onSelect = viewModel::select, onRetry = viewModel::retry)
}

/** Stateless content: previewable from [SleepPreviewData]. */
@Composable
fun SleepContent(
    state: SleepUiState,
    isDemo: Boolean,
    onSelect: (LocalDate) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).clearOfTabBar().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle(stringResource(Res.string.tab_sleep), isDemo)
        when (state) {
            SleepUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))

            is SleepUiState.Empty -> Text(state.message.asString(), style = MaterialTheme.typography.bodyLarge)

            is SleepUiState.Error -> {
                Text(state.message.asString(), color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
            }

            is SleepUiState.Content -> {
                DayPickerRow(state.picker, Span.Night, onSelect)
                NightCard(state.night)
                Score(state.rest)
                TrendCard(state.trend, onSelect)
                TemperatureCard(state.temperature)
            }
        }
    }
}

@Composable
private fun NightCard(night: NightDetails) = ChartCard {
    Column {
        Text(night.asleep.asString(), style = MaterialTheme.typography.displaySmall)
        Text(
            stringResource(Res.string.today_night_summary, night.inBed.asString(), night.efficiency.asString()),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Metric(stringResource(Res.string.sleep_bedtime), night.bedtime)
        Metric(stringResource(Res.string.sleep_wake_time), night.wakeTime)
    }
    night.hypnogram?.let { HypnogramChart(it) }
    night.note?.let {
        Text(
            it.asString(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    night.stages.forEach { StageRow(it) }
}

@Composable
private fun StageRow(total: StageTotal) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Swatch(total.stage)
        Text(stringResource(total.stage.label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(total.duration.asString(), style = MaterialTheme.typography.bodyMedium)
        Text(
            "· ${total.share.asString()}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
