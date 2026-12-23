package emirkuljanin.one.ring.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import emirkuljanin.one.ring.ui.components.Metric
import emirkuljanin.one.ring.ui.components.Score
import emirkuljanin.one.ring.ui.components.ScreenTitle
import emirkuljanin.one.ring.ui.components.UsualComparison

/** Stateful entry: collects the ViewModel's state and forwards events. */
@Composable
fun TodayScreen(viewModel: TodayViewModel, isDemo: Boolean) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val refreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    TodayContent(
        state = state,
        isDemo = isDemo,
        onRetry = viewModel::retry,
        isRefreshing = refreshing,
        onRefresh = viewModel::refresh,
    )
}

/** Stateless content: previewable from [TodayPreviewData]. Pull to refresh runs a sync. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayContent(
    state: TodayUiState,
    isDemo: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
) {
    PullToRefreshBox(isRefreshing = isRefreshing, onRefresh = onRefresh, modifier = modifier.fillMaxSize()) {
        TodayColumn(state, isDemo, onRetry)
    }
}

@Composable
private fun TodayColumn(state: TodayUiState, isDemo: Boolean, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle("Today", isDemo)
        when (state) {
            TodayUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))

            is TodayUiState.Empty -> {
                Text(state.message, style = MaterialTheme.typography.bodyLarge)
                state.activity?.let { Activity(it) }
                state.motion?.let { Score(it) }
            }

            is TodayUiState.Error -> {
                Text(state.message, color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry) { Text("Retry") }
            }

            is TodayUiState.Content -> {
                LastNight(state.lastNight)
                Score(state.rest)
                Score(state.recharge)
                ValuesCard("Heart vs usual", state.heart.night) {
                    Compared("Resting HR", state.heart.restingHr)
                    Compared("HRV", state.heart.hrv)
                }
                ValuesCard("SpO2", state.spo2.night) { Compared("Average", state.spo2.average) }
                Activity(state.activity)
                state.motion?.let { Score(it) }
            }
        }
    }
}

@Composable
private fun LastNight(card: LastNightCard) {
    Card(
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = "${card.title}: asleep ${card.asleep}, in bed ${card.inBed}, " +
                "efficiency ${card.efficiency}"
        },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(card.title, style = MaterialTheme.typography.titleMedium)
            Text(card.asleep, style = MaterialTheme.typography.displaySmall)
            Text(
                "asleep · ${card.inBed} in bed · ${card.efficiency} efficiency",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun Activity(card: ActivityCard) = ValuesCard("Activity", card.subtitle, card.note) {
    Metric("Steps", card.steps)
    Metric("Active", card.activeKcal)
}

@Composable
private fun ValuesCard(title: String, subtitle: String, note: String? = null, values: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp)) { values() }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun Compared(label: String, value: UsualComparison) = Column(Modifier.semantics(mergeDescendants = true) {}) {
    Metric(label, value.value)
    Text(value.comparison, style = MaterialTheme.typography.bodySmall)
}
