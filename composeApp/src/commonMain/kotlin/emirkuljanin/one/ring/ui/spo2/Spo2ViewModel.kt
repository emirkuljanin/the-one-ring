package emirkuljanin.one.ring.ui.spo2

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.data.SummaryRepository
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.settings.RingSettings
import emirkuljanin.one.ring.ui.components.NO_NIGHTS_YET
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
 * SpO2 tab: last night's average and curve, and 30 nights. It reads the shared [SummaryRepository].
 *
 * @param settings for whether the ring is set to measure SpO2
 * @param ticks when to look at the date again, so "Last night" and the window stay true after midnight.
 */
class Spo2ViewModel(
    private val summaryRepository: SummaryRepository,
    settings: Flow<RingSettings>,
    timeZone: TimeZone,
    ticks: Flow<Unit> = everyMinute(),
    today: () -> LocalDate,
) : ViewModel() {
    val state: StateFlow<Spo2UiState> = combine(
        summaryRepository.state,
        dayChanges(ticks, today),
        settings,
    ) { summary, date, ring ->
        summary.toSpo2UiState(date, timeZone, ring.measurements?.spo2On)
    }.stateIn(viewModelScope, whileOnScreen, summaryRepository.state.value.toSpo2UiState(today(), timeZone))

    fun retry() {
        viewModelScope.launch { summaryRepository.refresh() }
    }
}

internal fun SummaryState.toSpo2UiState(
    today: LocalDate,
    timeZone: TimeZone,
    ringMeasures: Boolean? = null,
): Spo2UiState = when (this) {
    SummaryState.Loading -> Spo2UiState.Loading

    is SummaryState.NoData -> Spo2UiState.Empty(reason.message())

    is SummaryState.Failed -> Spo2UiState.Error(error.whileReading())

    is SummaryState.Ready ->
        if (summary.mainSleeps.isEmpty()) {
            Spo2UiState.Empty(NO_NIGHTS_YET)
        } else {
            // Demo nights have nothing to do with the linked ring.
            summary.toSpo2Content(today, timeZone, ringMeasures.takeUnless { fromDemo })
        }
}
