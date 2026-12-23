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
import emirkuljanin.one.ring.ui.components.whileReading
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/**
 * Heart tab: resting heart rate and HRV over 30 nights from the shared [SummaryRepository], and today's heart
 * rate by the hour. The hours are a slower query of their own, and the nights never wait for it.
 *
 * @param isDemo the current data source, which the hours are read from. Hours of one source are never shown
 *   next to nights of the other.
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
        val fromDemo: Boolean,
        val hours: TodayByHour,
    )

    private val summaryAndDate = combine(summaryRepository.state, dayChanges(ticks, today), ::Pair)

    /**
     * Shared on its own, so the nights never wait for it: cancelling doesn't stop Rust, and the next query only
     * starts once the last one has returned. The last value outlives a visit, so the old chart stays until the
     * same day has been read again.
     */
    private val loaded: StateFlow<LoadedHours?> = summaryAndDate.transformLatest { (summary, date) ->
        if (summary !is SummaryState.Ready || summary.summary.mainSleeps.isEmpty()) return@transformLatest
        if (!summary.isCurrent()) return@transformLatest
        val hours = heartRateRepository.hours(date).toTodayByHour()
        // A newer summary drops this answer, and so does a switch to the other source while it was read.
        currentCoroutineContext().ensureActive()
        if (summary.isCurrent()) emit(LoadedHours(date, summary.fromDemo, hours))
    }.stateIn(viewModelScope, whileOnScreen, null)

    val state: StateFlow<HeartUiState> = combine(summaryAndDate, loaded) { (summary, date), last ->
        val source = (summary as? SummaryState.Ready)?.fromDemo
        val matching = last?.takeIf { it.date == date && it.fromDemo == source }
        summary.toHeartUiState(date, matching?.hours ?: loadingHours)
    }.stateIn(viewModelScope, whileOnScreen, summaryRepository.state.value.toHeartUiState(today(), loadingHours))

    /** The switch flips before the nights are reloaded. The hours are always read from the current source. */
    private fun SummaryState.Ready.isCurrent() = fromDemo == isDemo()

    fun retry() {
        viewModelScope.launch { summaryRepository.refresh() }
    }
}

internal fun SummaryState.toHeartUiState(today: LocalDate, hours: TodayByHour): HeartUiState = when (this) {
    SummaryState.Loading -> HeartUiState.Loading

    is SummaryState.NoData -> HeartUiState.Empty(reason.message())

    is SummaryState.Failed -> HeartUiState.Error(error.whileReading())

    is SummaryState.Ready ->
        if (summary.mainSleeps.isEmpty()) {
            HeartUiState.Empty(NO_NIGHTS_YET)
        } else {
            heartContent(summary.mainSleeps, today, hours)
        }
}
