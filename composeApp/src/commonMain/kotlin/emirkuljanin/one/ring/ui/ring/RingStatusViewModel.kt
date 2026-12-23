package emirkuljanin.one.ring.ui.ring

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.data.SummaryRepository
import emirkuljanin.one.ring.ui.components.everyMinute
import emirkuljanin.one.ring.ui.components.whileOnScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Device → "Ring and battery": what the last sync stored about the ring. It only reads the shared
 * [SummaryRepository] and never asks the ring (docs/product.md → Battery).
 *
 * @param ticks when to work out the reading's age again
 */
@OptIn(ExperimentalTime::class)
class RingStatusViewModel(
    private val summaryRepository: SummaryRepository,
    clock: Clock,
    timeZone: TimeZone,
    ticks: Flow<Unit> = everyMinute(),
) : ViewModel() {
    val state: StateFlow<RingStatusUiState> = combine(summaryRepository.state, ticks) { summary, _ ->
        summary.toRingStatusUiState(clock.now(), timeZone)
    }.stateIn(
        viewModelScope,
        whileOnScreen,
        summaryRepository.state.value.toRingStatusUiState(clock.now(), timeZone),
    )

    fun retry() {
        viewModelScope.launch { summaryRepository.refresh() }
    }
}
