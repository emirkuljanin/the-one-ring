package emirkuljanin.one.ring.ui.activity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import emirkuljanin.one.ring.core.domain.model.ACTIVE_HOUR_MET
import emirkuljanin.one.ring.ui.charts.BarsChart
import emirkuljanin.one.ring.ui.components.ChartCard
import emirkuljanin.one.ring.ui.components.ChartTitle
import emirkuljanin.one.ring.ui.components.DayPickerRow
import emirkuljanin.one.ring.ui.components.Metric
import emirkuljanin.one.ring.ui.components.Score
import emirkuljanin.one.ring.ui.components.ScreenTitle
import emirkuljanin.one.ring.ui.theme.LocalChartColors
import kotlinx.datetime.LocalDate

/** Stateful entry: collects the ViewModel's state and forwards events. */
@Composable
fun ActivityScreen(viewModel: ActivityViewModel, isDemo: Boolean) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ActivityContent(state, isDemo, onSelect = viewModel::select, onRetry = viewModel::retry)
}

/** Stateless content: previewable from [ActivityPreviewData]. */
@Composable
fun ActivityContent(
    state: ActivityUiState,
    isDemo: Boolean,
    onSelect: (LocalDate) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle("Activity", isDemo)
        when (state) {
            ActivityUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))

            is ActivityUiState.Empty -> Text(state.message, style = MaterialTheme.typography.bodyLarge)

            is ActivityUiState.Error -> {
                Text(state.message, color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry) { Text("Retry") }
            }

            is ActivityUiState.Content -> {
                DayPickerRow(state.picker, noun = "day", onSelect)
                DayCard(state.day)
                Score(state.motion)
                TrendCard(state.trend, onSelect)
            }
        }
    }
}

@Composable
private fun DayCard(day: DayDetails) = ChartCard {
    Column {
        Text(day.steps, style = MaterialTheme.typography.displaySmall)
        Text("steps", style = MaterialTheme.typography.bodyMedium)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Metric("Active", day.activeKcal)
        Metric("Total", day.totalKcal)
        Metric("Distance", day.distance)
    }
    day.byHour?.let {
        ChartTitle(
            "Movement by the hour",
            "Average effort above rest, in MET. Walking is about 2. From $ACTIVE_HOUR_MET it's an active hour",
        )
        BarsChart(it, listOf(LocalChartColors.current.series))
    }
    Text(
        day.note,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The last 14 days. Tapping a bar picks its day. */
@Composable
internal fun TrendCard(trend: StepsTrend, onSelect: (LocalDate) -> Unit) = ChartCard {
    ChartTitle("Last ${trend.dates.size} days", "Steps per day")
    if (trend.emptyNote != null) {
        Text(trend.emptyNote, style = MaterialTheme.typography.bodyMedium)
    } else {
        BarsChart(trend.bars, listOf(LocalChartColors.current.series), onSelect = { onSelect(trend.dates[it]) })
    }
}
