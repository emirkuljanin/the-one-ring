package emirkuljanin.one.ring.ui.heart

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
import emirkuljanin.one.ring.ui.charts.RangeBarsChart
import emirkuljanin.one.ring.ui.components.ChartCard
import emirkuljanin.one.ring.ui.components.ChartTitle
import emirkuljanin.one.ring.ui.components.MetricTrend
import emirkuljanin.one.ring.ui.components.ScreenTitle
import emirkuljanin.one.ring.ui.components.TrendChart
import emirkuljanin.one.ring.ui.heart.live.LiveHeartRateCard
import emirkuljanin.one.ring.ui.heart.live.LiveHeartRateViewModel
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.heart_hrv_subtitle
import emirkuljanin.one.ring.ui.resources.heart_resting_subtitle
import emirkuljanin.one.ring.ui.resources.heart_today_subtitle
import emirkuljanin.one.ring.ui.resources.heart_today_title
import emirkuljanin.one.ring.ui.resources.metric_hrv
import emirkuljanin.one.ring.ui.resources.metric_resting_hr
import emirkuljanin.one.ring.ui.resources.retry
import emirkuljanin.one.ring.ui.resources.tab_heart
import emirkuljanin.one.ring.ui.shell.clearOfTabBar
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.asString
import emirkuljanin.one.ring.ui.text.joined
import org.jetbrains.compose.resources.stringResource

/** Stateful entry: collects the ViewModel's state and forwards events. */
@Composable
fun HeartScreen(viewModel: HeartViewModel, liveViewModel: LiveHeartRateViewModel, isDemo: Boolean) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    HeartContent(state, isDemo, onRetry = viewModel::retry, live = { LiveHeartRateCard(liveViewModel) })
}

/**
 * Stateless content: previewable from [HeartPreviewData].
 * @param live the "Live heart rate" card. It needs no stored data, so it's there in every state.
 */
@Composable
fun HeartContent(
    state: HeartUiState,
    isDemo: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    live: @Composable () -> Unit = {},
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).clearOfTabBar().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle(stringResource(Res.string.tab_heart), isDemo)
        live()
        when (state) {
            HeartUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))

            is HeartUiState.Empty -> Text(state.message.asString(), style = MaterialTheme.typography.bodyLarge)

            is HeartUiState.Error -> {
                Text(state.message.asString(), color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
            }

            is HeartUiState.Content -> {
                MetricCard(
                    stringResource(Res.string.metric_resting_hr),
                    stringResource(Res.string.heart_resting_subtitle),
                    state.night,
                    state.restingHr,
                )
                MetricCard(
                    stringResource(Res.string.metric_hrv),
                    stringResource(Res.string.heart_hrv_subtitle),
                    state.night,
                    state.hrv,
                )
                TodayCard(state.today)
            }
        }
    }
}

@Composable
private fun MetricCard(title: String, subtitle: String, night: UiText, trend: MetricTrend) = ChartCard {
    ChartTitle(title, subtitle)
    Column {
        Text(trend.latest.value.asString(), style = MaterialTheme.typography.displaySmall)
        Text(
            listOf(night, trend.latest.comparison).joined(" · ").asString(),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    TrendChart(trend)
}

@Composable
private fun TodayCard(today: TodayByHour) = ChartCard {
    ChartTitle(stringResource(Res.string.heart_today_title), stringResource(Res.string.heart_today_subtitle))
    today.chart?.let { RangeBarsChart(it) }
    today.note?.let { Text(it.asString(), style = MaterialTheme.typography.bodyMedium) }
}
