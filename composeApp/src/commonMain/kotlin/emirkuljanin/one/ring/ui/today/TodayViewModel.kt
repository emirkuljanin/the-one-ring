package emirkuljanin.one.ring.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.core.data.SummaryRepository
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.data.SyncCoordinator
import emirkuljanin.one.ring.core.data.SyncOutcome
import emirkuljanin.one.ring.core.data.SyncTrigger
import emirkuljanin.one.ring.core.domain.model.Night
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

/**
 * Today tab. Phase 2 shows the "last night" card. The other cards from docs/product.md come
 * with their features. It observes the shared [SummaryRepository], and asks for a refresh if
 * nothing is loaded yet. Pull to refresh runs a sync through the shared [SyncCoordinator].
 */
class TodayViewModel(
    private val summaryRepository: SummaryRepository,
    private val syncCoordinator: SyncCoordinator,
    private val today: () -> LocalDate,
) : ViewModel() {
    val state: StateFlow<TodayUiState> = summaryRepository.state
        .map { it.toTodayUiState(today()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, TodayUiState.Loading)

    /** True while any sync runs, whoever started it. */
    val isRefreshing: StateFlow<Boolean> = syncCoordinator.state
        .map { it.isSyncing }
        .stateIn(viewModelScope, SharingStarted.Eagerly, syncCoordinator.state.value.isSyncing)

    init {
        if (summaryRepository.state.value is SummaryState.Loading) retry()
    }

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

    is SummaryState.NoData -> TodayUiState.Empty(
        when (reason) {
            NoDataReason.NotPaired -> "Not paired yet: pair your ring on the Device tab"
            NoDataReason.NotSynced -> "No data yet: sync your ring"
        },
    )

    is SummaryState.Failed -> TodayUiState.Error(error.message ?: "Something went wrong")

    is SummaryState.Ready ->
        summary.lastNight
            ?.let { TodayUiState.Content(it.toCard(today)) }
            ?: TodayUiState.Empty("No nights yet: wear your ring to sleep, then sync")
}

internal fun Night.toCard(today: LocalDate) = LastNightCard(
    title = if (wakeDate == today) "Last night" else "Night to ${wakeDate.shortLabel()}",
    asleep = asleepMin?.let { formatDuration(it.roundToInt()) } ?: DASH,
    inBed = inBedHours?.let { formatDuration((it * MINUTES_PER_HOUR).roundToInt()) } ?: DASH,
    efficiency = efficiencyPct?.let { "${it.roundToInt()} %" } ?: DASH,
    restingHr = restingHrBpm?.let { "${it.roundToInt()} bpm" } ?: DASH,
    hrv = hrvRmssdMs?.let { "${it.roundToInt()} ms" } ?: DASH,
)

private const val DASH = "—"
private const val MINUTES_PER_HOUR = 60

// Day and month names are shortened to three letters.
private const val SHORT_NAME_CHARS = 3

internal fun formatDuration(totalMinutes: Int): String =
    "${totalMinutes / MINUTES_PER_HOUR} h ${totalMinutes % MINUTES_PER_HOUR} min"

/** "Sun 14 Dec", without platform date formatters. */
internal fun LocalDate.shortLabel(): String {
    fun String.cap3() = take(SHORT_NAME_CHARS).lowercase().replaceFirstChar { it.uppercase() }
    return "${dayOfWeek.name.cap3()} $day ${month.name.cap3()}"
}
