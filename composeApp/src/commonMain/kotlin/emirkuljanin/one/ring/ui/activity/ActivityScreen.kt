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
import emirkuljanin.one.ring.ui.components.Span
import emirkuljanin.one.ring.ui.components.tenthsLabel
import emirkuljanin.one.ring.ui.components.toTenths
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.activity_active
import emirkuljanin.one.ring.ui.resources.activity_by_hour_subtitle
import emirkuljanin.one.ring.ui.resources.activity_by_hour_title
import emirkuljanin.one.ring.ui.resources.activity_distance
import emirkuljanin.one.ring.ui.resources.activity_steps_unit
import emirkuljanin.one.ring.ui.resources.activity_total
import emirkuljanin.one.ring.ui.resources.activity_trend_subtitle
import emirkuljanin.one.ring.ui.resources.activity_trend_title
import emirkuljanin.one.ring.ui.resources.retry
import emirkuljanin.one.ring.ui.resources.tab_activity
import emirkuljanin.one.ring.ui.shell.clearOfTabBar
import emirkuljanin.one.ring.ui.text.asString
import emirkuljanin.one.ring.ui.theme.LocalChartColors
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

private val ACTIVE_HOUR_MET_LABEL = tenthsLabel(ACTIVE_HOUR_MET.toTenths())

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
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).clearOfTabBar().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle(stringResource(Res.string.tab_activity), isDemo)
        when (state) {
            ActivityUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))

            is ActivityUiState.Empty -> Text(state.message.asString(), style = MaterialTheme.typography.bodyLarge)

            is ActivityUiState.Error -> {
                Text(state.message.asString(), color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
            }

            is ActivityUiState.Content -> {
                DayPickerRow(state.picker, Span.Day, onSelect)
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
        Text(day.steps.asString(), style = MaterialTheme.typography.displaySmall)
        Text(stringResource(Res.string.activity_steps_unit), style = MaterialTheme.typography.bodyMedium)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Metric(stringResource(Res.string.activity_active), day.activeKcal)
        Metric(stringResource(Res.string.activity_total), day.totalKcal)
        Metric(stringResource(Res.string.activity_distance), day.distance)
    }
    day.byHour?.let {
        ChartTitle(
            stringResource(Res.string.activity_by_hour_title),
            stringResource(Res.string.activity_by_hour_subtitle, ACTIVE_HOUR_MET_LABEL.asString()),
        )
        BarsChart(it, listOf(LocalChartColors.current.series))
    }
    Text(
        day.note.asString(),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** The last 14 days. Tapping a bar picks its day. */
@Composable
internal fun TrendCard(trend: StepsTrend, onSelect: (LocalDate) -> Unit) = ChartCard {
    ChartTitle(
        stringResource(Res.string.activity_trend_title, trend.dates.size),
        stringResource(Res.string.activity_trend_subtitle),
    )
    if (trend.emptyNote != null) {
        Text(trend.emptyNote.asString(), style = MaterialTheme.typography.bodyMedium)
    } else {
        BarsChart(trend.bars, listOf(LocalChartColors.current.series), onSelect = { onSelect(trend.dates[it]) })
    }
}
