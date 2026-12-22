package emirkuljanin.one.ring.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.data.SummaryRepository
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.data.SyncCoordinator
import emirkuljanin.one.ring.core.data.SyncOutcome
import emirkuljanin.one.ring.core.data.SyncTrigger
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.ui.components.DASH
import emirkuljanin.one.ring.ui.components.NO_NIGHTS_YET
import emirkuljanin.one.ring.ui.components.dayChanges
import emirkuljanin.one.ring.ui.components.everyMinute
import emirkuljanin.one.ring.ui.components.message
import emirkuljanin.one.ring.ui.components.minutesLabel
import emirkuljanin.one.ring.ui.components.nightTitle
import emirkuljanin.one.ring.ui.components.percentLabel
import emirkuljanin.one.ring.ui.components.whileOnScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

/**
 * Today tab. Phase 2 shows the "last night" card. The other cards from docs/product.md come
 * with their features. It observes the shared [SummaryRepository], which `AppContainer`
 * loads at the start. Pull to refresh runs a sync through the shared [SyncCoordinator].
 *
 * @param ticks when to look at the date again, so "Last night" stays true after midnight.
 */
class TodayViewModel(
    private val summaryRepository: SummaryRepository,
    private val syncCoordinator: SyncCoordinator,
    ticks: Flow<Unit> = everyMinute(),
    private val today: () -> LocalDate,
) : ViewModel() {
    val state: StateFlow<TodayUiState> = combine(summaryRepository.state, dayChanges(ticks, today)) { summary, _ ->
        summary.toTodayUiState(today())
    }
        .stateIn(viewModelScope, whileOnScreen, TodayUiState.Loading)

    /** True while any sync runs, whoever started it. */
    val isRefreshing: StateFlow<Boolean> = syncCoordinator.state
        .map { it.isSyncing }
        .stateIn(viewModelScope, SharingStarted.Eagerly, syncCoordinator.state.value.isSyncing)

    fun retry() {
        viewModelScope.launch { summaryRepository.refresh() }
    }

    /** Pull to refresh: sync, then reload. A successful sync already reloads the summary. */
    fun refresh() {
        viewModelScope.launch {
            if (syncCoordinator.syncNow(SyncTrigger.Manual) !is SyncOutcome.Success) summaryRepository.refresh()
        }
    }
}

internal fun SummaryState.toTodayUiState(today: LocalDate): TodayUiState = when (this) {
    SummaryState.Loading -> TodayUiState.Loading

    is SummaryState.NoData -> TodayUiState.Empty(reason.message())

    is SummaryState.Failed -> TodayUiState.Error(error.message ?: "Something went wrong")

    is SummaryState.Ready ->
        summary.lastNight
            ?.let { TodayUiState.Content(it.toCard(today)) }
            ?: TodayUiState.Empty(NO_NIGHTS_YET)
}

internal fun Night.toCard(today: LocalDate) = LastNightCard(
    title = nightTitle(wakeDate, today),
    asleep = minutesLabel(asleepMin),
    inBed = minutesLabel(inBedMin),
    efficiency = percentLabel(efficiencyPct),
    restingHr = restingHrBpm?.let { "${it.roundToInt()} bpm" } ?: DASH,
    hrv = hrvRmssdMs?.let { "${it.roundToInt()} ms" } ?: DASH,
)
