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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/**
 * Heart tab: resting heart rate and HRV over 30 nights from the shared [SummaryRepository], and today's heart
 * rate by the hour. The nights show at once; the hours follow, because they are a query of their own.
 *
 * @param ticks when to look at the date again, so "Last night" and the windows stay true after midnight.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HeartViewModel(
    private val summaryRepository: SummaryRepository,
    heartRateRepository: HeartRateRepository,
    ticks: Flow<Unit> = everyMinute(),
    today: () -> LocalDate,
) : ViewModel() {
    // transformLatest: a new summary (a sync, or another data source) drops an hourly query that still runs.
    val state: StateFlow<HeartUiState> = combine(summaryRepository.state, dayChanges(ticks, today), ::Pair)
        .transformLatest { (summary, date) ->
            val nights = summary.toHeartUiState(date)
            emit(nights)
            if (nights is HeartUiState.Content) {
                emit(nights.copy(today = heartRateRepository.hours(date).toTodayByHour()))
            }
        }
        .stateIn(viewModelScope, whileOnScreen, summaryRepository.state.value.toHeartUiState(today()))

    fun retry() {
        viewModelScope.launch { summaryRepository.refresh() }
    }
}

internal fun SummaryState.toHeartUiState(today: LocalDate): HeartUiState = when (this) {
    SummaryState.Loading -> HeartUiState.Loading

    is SummaryState.NoData -> HeartUiState.Empty(reason.message())

    is SummaryState.Failed -> HeartUiState.Error(error.message ?: "Something went wrong")

    is SummaryState.Ready ->
        if (summary.mainSleeps.isEmpty()) {
            HeartUiState.Empty(NO_NIGHTS_YET)
        } else {
            heartContent(summary.mainSleeps, today, loadingHours)
        }
}
