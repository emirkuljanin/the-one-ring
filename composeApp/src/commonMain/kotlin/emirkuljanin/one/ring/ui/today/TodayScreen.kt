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
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.activity_active
import emirkuljanin.one.ring.ui.resources.input_hrv
import emirkuljanin.one.ring.ui.resources.input_resting_hr
import emirkuljanin.one.ring.ui.resources.input_steps
import emirkuljanin.one.ring.ui.resources.metric_spo2
import emirkuljanin.one.ring.ui.resources.retry
import emirkuljanin.one.ring.ui.resources.tab_activity
import emirkuljanin.one.ring.ui.resources.tab_today
import emirkuljanin.one.ring.ui.resources.today_heart_vs_usual
import emirkuljanin.one.ring.ui.resources.today_night_description
import emirkuljanin.one.ring.ui.resources.today_night_summary
import emirkuljanin.one.ring.ui.resources.today_spo2_average
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.asString
import emirkuljanin.one.ring.ui.text.joined
import emirkuljanin.one.ring.ui.text.uiText
import org.jetbrains.compose.resources.stringResource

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
        ScreenTitle(stringResource(Res.string.tab_today), isDemo)
        when (state) {
            TodayUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))

            is TodayUiState.Empty -> {
                Text(state.message.asString(), style = MaterialTheme.typography.bodyLarge)
                state.activity?.let { Activity(it) }
                state.motion?.let { Score(it) }
            }

            is TodayUiState.Error -> {
                Text(state.message.asString(), color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
            }

            is TodayUiState.Content -> {
                LastNight(state.lastNight)
                Score(state.rest)
                Score(state.recharge)
                ValuesCard(stringResource(Res.string.today_heart_vs_usual), state.heart.night) {
                    Compared(stringResource(Res.string.input_resting_hr), state.heart.restingHr)
                    Compared(stringResource(Res.string.input_hrv), state.heart.hrv)
                }
                ValuesCard(stringResource(Res.string.metric_spo2), state.spo2.night) {
                    Compared(stringResource(Res.string.today_spo2_average), state.spo2.average)
                }
                Activity(state.activity)
                state.motion?.let { Score(it) }
            }
        }
    }
}

@Composable
private fun LastNight(card: LastNightCard) {
    val night = uiText(Res.string.today_night_description, card.title, card.asleep, card.inBed, card.efficiency)
    val description = listOfNotNull(night, card.note).joined().asString()
    Card(modifier = Modifier.fillMaxWidth().semantics { contentDescription = description }) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(card.title.asString(), style = MaterialTheme.typography.titleMedium)
            Text(card.asleep.asString(), style = MaterialTheme.typography.displaySmall)
            Text(
                stringResource(Res.string.today_night_summary, card.inBed.asString(), card.efficiency.asString()),
                style = MaterialTheme.typography.bodyMedium,
            )
            card.note?.let { Text(it.asString(), style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun Activity(card: ActivityCard) =
    ValuesCard(stringResource(Res.string.tab_activity), card.subtitle, card.note) {
        Metric(stringResource(Res.string.input_steps), card.steps)
        Metric(stringResource(Res.string.activity_active), card.activeKcal)
    }

@Composable
private fun ValuesCard(title: String, subtitle: UiText, note: UiText? = null, values: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle.asString(), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp)) { values() }
            note?.let { Text(it.asString(), style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun Compared(label: String, value: UsualComparison) = Column(Modifier.semantics(mergeDescendants = true) {}) {
    Metric(label, value.value)
    Text(value.comparison.asString(), style = MaterialTheme.typography.bodySmall)
}
