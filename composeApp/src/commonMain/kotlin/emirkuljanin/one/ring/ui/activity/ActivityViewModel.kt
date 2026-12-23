package emirkuljanin.one.ring.ui.activity

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.data.SummaryRepository
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.ui.components.dayChanges
import emirkuljanin.one.ring.ui.components.everyMinute
import emirkuljanin.one.ring.ui.components.message
import emirkuljanin.one.ring.ui.components.whileOnScreen
import emirkuljanin.one.ring.ui.components.whileReading
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.activity_none_yet
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/**
 * Activity tab: one day in detail, and the steps of the last 14 days. It reads the shared [SummaryRepository].
 *
 * @param ticks when to look at the date again, so "Today" and the window stay true after midnight.
 */
class ActivityViewModel(
    private val summaryRepository: SummaryRepository,
    ticks: Flow<Unit> = everyMinute(),
    private val today: () -> LocalDate,
) : ViewModel() {
    /** `null` follows today. */
    private val picked = MutableStateFlow<LocalDate?>(null)

    val state: StateFlow<ActivityUiState> =
        combine(summaryRepository.state, picked, dayChanges(ticks, today)) { summary, date, now ->
            summary.toActivityUiState(date, now)
        }.stateIn(viewModelScope, whileOnScreen, summaryRepository.state.value.toActivityUiState(null, today()))

    fun select(date: LocalDate) {
        picked.value = date.takeIf { it != today() }
    }

    fun retry() {
        viewModelScope.launch { summaryRepository.refresh() }
    }
}

internal fun SummaryState.toActivityUiState(picked: LocalDate?, today: LocalDate): ActivityUiState = when (this) {
    SummaryState.Loading -> ActivityUiState.Loading

    is SummaryState.NoData -> ActivityUiState.Empty(reason.message())

    is SummaryState.Failed -> ActivityUiState.Error(error.whileReading())

    is SummaryState.Ready ->
        if (summary.activityDays.isEmpty()) {
            ActivityUiState.Empty(uiText(Res.string.activity_none_yet))
        } else {
            activityContent(summary, picked, today)
        }
}
