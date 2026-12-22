package emirkuljanin.one.ring.ui.sleep

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.data.SummaryRepository
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.ui.components.NO_NIGHTS_YET
import emirkuljanin.one.ring.ui.components.message
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/** Sleep tab: one night in detail, and the last 14 nights. It reads the shared [SummaryRepository]. */
class SleepViewModel(
    private val summaryRepository: SummaryRepository,
    private val timeZone: TimeZone,
    private val today: () -> LocalDate,
) : ViewModel() {
    /** `null` follows the newest night, so a sync moves the screen on to it. */
    private val picked = MutableStateFlow<LocalDate?>(null)

    val state: StateFlow<SleepUiState> = combine(summaryRepository.state, picked) { summary, date ->
        summary.toSleepUiState(date, today(), timeZone)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, SleepUiState.Loading)

    /** Shows the night that ended on [wakeDate]. A date without a night is ignored. */
    fun select(wakeDate: LocalDate) {
        val nights = (state.value as? SleepUiState.Content)?.picker?.nights.orEmpty()
        val index = nights.indexOfFirst { it.wakeDate == wakeDate }
        if (index >= 0) picked.value = wakeDate.takeIf { index > 0 }
    }

    fun retry() {
        viewModelScope.launch { summaryRepository.refresh() }
    }
}

internal fun SummaryState.toSleepUiState(picked: LocalDate?, today: LocalDate, timeZone: TimeZone): SleepUiState =
    when (this) {
        SummaryState.Loading -> SleepUiState.Loading

        is SummaryState.NoData -> SleepUiState.Empty(reason.message())

        is SummaryState.Failed -> SleepUiState.Error(error.message ?: "Something went wrong")

        is SummaryState.Ready ->
            if (summary.mainSleeps.isEmpty()) {
                SleepUiState.Empty(NO_NIGHTS_YET)
            } else {
                sleepContent(summary.mainSleeps, picked, today, timeZone)
            }
    }
