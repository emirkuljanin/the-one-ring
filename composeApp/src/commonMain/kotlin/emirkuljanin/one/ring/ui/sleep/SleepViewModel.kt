package emirkuljanin.one.ring.ui.sleep

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.data.SummaryRepository
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.ui.components.NO_NIGHTS_YET
import emirkuljanin.one.ring.ui.components.PickedDate
import emirkuljanin.one.ring.ui.components.dayChanges
import emirkuljanin.one.ring.ui.components.everyMinute
import emirkuljanin.one.ring.ui.components.message
import emirkuljanin.one.ring.ui.components.whileOnScreen
import emirkuljanin.one.ring.ui.components.whileReading
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/**
 * Sleep tab: one night in detail, and the last 14 nights. It reads the shared [SummaryRepository].
 *
 * @param savedState keeps the picked night when Android ends the app in the background.
 * @param ticks when to look at the date again, so "Last night" and the window stay true after midnight.
 */
class SleepViewModel(
    private val summaryRepository: SummaryRepository,
    savedState: SavedStateHandle,
    private val timeZone: TimeZone,
    ticks: Flow<Unit> = everyMinute(),
    private val today: () -> LocalDate,
) : ViewModel() {
    /** `null` follows the newest night, so a sync moves the screen on to it. */
    private val picked = PickedDate(savedState)

    val state: StateFlow<SleepUiState> = combine(summaryRepository.state, picked.changes, dayChanges(ticks, today)) {
            summary,
            date,
            _,
        ->
        summary.toSleepUiState(date, today(), timeZone)
    }.stateIn(
        viewModelScope,
        whileOnScreen,
        summaryRepository.state.value.toSleepUiState(picked.date, today(), timeZone),
    )

    /** Shows the night that ended on [wakeDate]. A date without a night is ignored. */
    fun select(wakeDate: LocalDate) {
        val nights = (state.value as? SleepUiState.Content)?.picker?.options.orEmpty()
        val index = nights.indexOfFirst { it.date == wakeDate }
        if (index >= 0) picked.pick(wakeDate.takeIf { index > 0 })
    }

    fun retry() {
        viewModelScope.launch { summaryRepository.refresh() }
    }
}

internal fun SummaryState.toSleepUiState(picked: LocalDate?, today: LocalDate, timeZone: TimeZone): SleepUiState =
    when (this) {
        SummaryState.Loading -> SleepUiState.Loading

        is SummaryState.NoData -> SleepUiState.Empty(reason.message())

        is SummaryState.Failed -> SleepUiState.Error(error.whileReading())

        is SummaryState.Ready ->
            if (summary.mainSleeps.isEmpty()) {
                SleepUiState.Empty(NO_NIGHTS_YET)
            } else {
                sleepContent(summary, picked, today, timeZone)
            }
    }
