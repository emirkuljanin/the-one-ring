package emirkuljanin.one.ring.ui.heart

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.data.HeartRateRepository
import emirkuljanin.one.ring.core.data.SummaryRepository
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.ui.components.NO_NIGHTS_YET
import emirkuljanin.one.ring.ui.components.dayChanges
import emirkuljanin.one.ring.ui.components.everyMinute
import emirkuljanin.one.ring.ui.components.message
import emirkuljanin.one.ring.ui.components.whileOnScreen
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/**
 * Heart tab: resting heart rate and HRV over 30 nights from the shared [SummaryRepository], and today's heart
 * rate by the hour. The hours are a slower query of their own, and the nights never wait for it.
 *
 * @param isDemo the current data source. Hours of one source are never shown next to nights of the other.
 * @param ticks when to look at the date again, so "Last night" and the windows stay true after midnight.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HeartViewModel(
    private val summaryRepository: SummaryRepository,
    private val heartRateRepository: HeartRateRepository,
    private val isDemo: () -> Boolean?,
    ticks: Flow<Unit> = everyMinute(),
    today: () -> LocalDate,
) : ViewModel() {
    private data class LoadedHours(
        val date: LocalDate,
        val fromDemo: Boolean?,
        val hours: TodayByHour,
    )

    /** Outlives a visit: a new query for the same day keeps the old chart until its answer is there. */
    private val loaded = MutableStateFlow<LoadedHours?>(null)

    private val summaryAndDate = combine(summaryRepository.state, dayChanges(ticks, today), ::Pair)

    private val content: Flow<HeartUiState> = combine(summaryAndDate, loaded) { (summary, date), last ->
        val sameSource = last?.takeIf { it.date == date && it.fromDemo == isDemo() }
        summary.toHeartUiState(date, sameSource?.hours ?: loadingHours)
    }

    /**
     * Fills [loaded] and emits nothing. A new summary drops the answer of a query that still runs. The next
     * query starts when that one has returned, because cancelling doesn't stop Rust.
     */
    private val loadHours: Flow<HeartUiState> = summaryAndDate.transformLatest { (summary, date) ->
        if (summary is SummaryState.Ready && summary.summary.mainSleeps.isNotEmpty()) {
            val fromDemo = isDemo()
            val hours = heartRateRepository.hours(date).toTodayByHour()
            loaded.value = LoadedHours(date, fromDemo, hours)
        }
    }

    val state: StateFlow<HeartUiState> = merge(content, loadHours)
        .stateIn(viewModelScope, whileOnScreen, summaryRepository.state.value.toHeartUiState(today(), loadingHours))

    fun retry() {
        viewModelScope.launch { summaryRepository.refresh() }
    }
}

internal fun SummaryState.toHeartUiState(today: LocalDate, hours: TodayByHour): HeartUiState = when (this) {
    SummaryState.Loading -> HeartUiState.Loading

    is SummaryState.NoData -> HeartUiState.Empty(reason.message())

    is SummaryState.Failed -> HeartUiState.Error(error.message ?: "Something went wrong")

    is SummaryState.Ready ->
        if (summary.mainSleeps.isEmpty()) {
            HeartUiState.Empty(NO_NIGHTS_YET)
        } else {
            heartContent(summary.mainSleeps, today, hours)
        }
}
