package emirkuljanin.one.ring.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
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
import emirkuljanin.one.ring.ui.shell.ComingSoonCard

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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Today", style = MaterialTheme.typography.headlineMedium)
            if (isDemo) AssistChip(onClick = {}, label = { Text("Demo data") })
        }
        when (state) {
            TodayUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))

            is TodayUiState.Empty -> Text(state.message, style = MaterialTheme.typography.bodyLarge)

            is TodayUiState.Error -> {
                Text(state.message, color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry) { Text("Retry") }
            }

            is TodayUiState.Content -> LastNight(state.lastNight)
        }
        ComingSoonCard("Heart and HRV vs usual", "resting HR and HRV against your baseline")
        ComingSoonCard("SpO2", "last night's average")
        ComingSoonCard("Activity", "today's steps and active calories")
        ComingSoonCard("Recharge", "your recovery score")
    }
}

@Composable
private fun LastNight(card: LastNightCard) {
    Card(
        modifier = Modifier.fillMaxWidth().semantics {
            contentDescription = "${card.title}: asleep ${card.asleep}, in bed ${card.inBed}, " +
                "efficiency ${card.efficiency}, resting heart rate ${card.restingHr}, HRV ${card.hrv}"
        },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(card.title, style = MaterialTheme.typography.titleMedium)
            Text(card.asleep, style = MaterialTheme.typography.displaySmall)
            Text(
                "asleep · ${card.inBed} in bed · ${card.efficiency} efficiency",
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Metric("Resting HR", card.restingHr)
                Metric("HRV", card.hrv)
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}
