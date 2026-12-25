package emirkuljanin.one.ring.ui.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import emirkuljanin.one.ring.ui.components.CardLink
import emirkuljanin.one.ring.ui.components.LinkCard
import emirkuljanin.one.ring.ui.components.LinkTitle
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
import emirkuljanin.one.ring.ui.resources.tab_heart
import emirkuljanin.one.ring.ui.resources.tab_sleep
import emirkuljanin.one.ring.ui.resources.tab_spo2
import emirkuljanin.one.ring.ui.resources.tab_today
import emirkuljanin.one.ring.ui.resources.today_heart_vs_usual
import emirkuljanin.one.ring.ui.resources.today_night_description
import emirkuljanin.one.ring.ui.resources.today_night_summary
import emirkuljanin.one.ring.ui.resources.today_spo2_average
import emirkuljanin.one.ring.ui.shell.clearOfTabBar
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.asString
import emirkuljanin.one.ring.ui.text.joined
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/** What the cards open. Every tab starts on what the card shows, not on what was picked there before. */
class TodayNavigation(
    val onSleep: () -> Unit,
    val onHeart: () -> Unit,
    val onSpo2: () -> Unit,
    /** The Activity tab on that day, or on today for `null`. */
    val onActivity: (day: LocalDate?) -> Unit,
) {
    internal val sleep = CardLink(Res.string.tab_sleep, onSleep)
    internal val heart = CardLink(Res.string.tab_heart, onHeart)
    internal val spo2 = CardLink(Res.string.tab_spo2, onSpo2)
    internal fun activity(day: LocalDate? = null) = CardLink(Res.string.tab_activity) { onActivity(day) }
}

/** Stateful entry: collects the ViewModel's state and forwards events. */
@Composable
fun TodayScreen(viewModel: TodayViewModel, isDemo: Boolean, navigation: TodayNavigation) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val refreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    TodayContent(
        state = state,
        isDemo = isDemo,
        navigation = navigation,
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
    navigation: TodayNavigation,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
) {
    PullToRefreshBox(isRefreshing = isRefreshing, onRefresh = onRefresh, modifier = modifier.fillMaxSize()) {
        TodayColumn(state, isDemo, navigation, onRetry)
    }
}

@Composable
private fun TodayColumn(state: TodayUiState, isDemo: Boolean, navigation: TodayNavigation, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).clearOfTabBar().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle(stringResource(Res.string.tab_today), isDemo)
        when (state) {
            TodayUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))

            is TodayUiState.Empty -> {
                Text(state.message.asString(), style = MaterialTheme.typography.bodyLarge)
                state.activity?.let { Activity(it, navigation.activity()) }
                state.motion?.let { Score(it.score, navigation.activity(it.day)) }
            }

            is TodayUiState.Error -> {
                Text(state.message.asString(), color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
            }

            is TodayUiState.Content -> {
                LastNight(state.lastNight, navigation.sleep)
                Score(state.rest, navigation.sleep)
                // No tab of its own: the Heart tab has the trends of what weighs most in it.
                Score(state.recharge, navigation.heart)
                ValuesCard(stringResource(Res.string.today_heart_vs_usual), state.heart.night, navigation.heart) {
                    Compared(stringResource(Res.string.input_resting_hr), state.heart.restingHr)
                    Compared(stringResource(Res.string.input_hrv), state.heart.hrv)
                }
                ValuesCard(stringResource(Res.string.metric_spo2), state.spo2.night, navigation.spo2) {
                    Compared(stringResource(Res.string.today_spo2_average), state.spo2.average)
                }
                Activity(state.activity, navigation.activity())
                state.motion?.let { Score(it.score, navigation.activity(it.day)) }
            }
        }
    }
}

@Composable
private fun LastNight(card: LastNightCard, link: CardLink) {
    val night = uiText(Res.string.today_night_description, card.title, card.asleep, card.inBed, card.efficiency)
    val description = listOfNotNull(night, card.note).joined().asString()
    LinkCard(link, Modifier.semantics { contentDescription = description }) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LinkTitle(link) { Text(card.title.asString(), style = MaterialTheme.typography.titleMedium) }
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
private fun Activity(card: ActivityCard, link: CardLink) =
    ValuesCard(stringResource(Res.string.tab_activity), card.subtitle, link, card.note) {
        Metric(stringResource(Res.string.input_steps), card.steps)
        Metric(stringResource(Res.string.activity_active), card.activeKcal)
    }

@Composable
private fun ValuesCard(
    title: String,
    subtitle: UiText,
    link: CardLink,
    note: UiText? = null,
    values: @Composable () -> Unit,
) {
    LinkCard(link) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LinkTitle(link) { Text(title, style = MaterialTheme.typography.titleMedium) }
            Text(subtitle.asString(), style = MaterialTheme.typography.bodyMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(24.dp)) { values() }
            note?.let { Text(it.asString(), style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun Compared(label: String, value: UsualComparison) = Column {
    Metric(label, value.value)
    Text(value.comparison.asString(), style = MaterialTheme.typography.bodySmall)
}
