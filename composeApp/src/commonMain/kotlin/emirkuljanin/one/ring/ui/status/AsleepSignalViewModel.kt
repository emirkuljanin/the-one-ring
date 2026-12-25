package emirkuljanin.one.ring.ui.status

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.data.SummaryRepository
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.domain.model.AsleepSignal
import emirkuljanin.one.ring.ui.components.DASH
import emirkuljanin.one.ring.ui.components.countLabel
import emirkuljanin.one.ring.ui.components.tenthsLabel
import emirkuljanin.one.ring.ui.components.whileOnScreen
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.signal_asleep
import emirkuljanin.one.ring.ui.resources.signal_awake
import emirkuljanin.one.ring.ui.resources.signal_details
import emirkuljanin.one.ring.ui.resources.signal_never
import emirkuljanin.one.ring.ui.resources.signal_unknown
import emirkuljanin.one.ring.ui.resources.unit_bpm
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlin.math.roundToInt

private const val AWAKE = 0
private const val ASLEEP = 1

/** The ring never sends another value: the decoder in the Rust core drops those. */
private val values = 0..2

private const val TENTHS = 10

/**
 * Diagnostics → "The ring's asleep signal": how often the ring sent each value. It reads the shared
 * [SummaryRepository], so it needs no query of its own.
 */
class AsleepSignalViewModel(summaryRepository: SummaryRepository) : ViewModel() {
    val state: StateFlow<AsleepSignalUiState> = summaryRepository.state
        .map { it.toAsleepSignalUiState() }
        .stateIn(viewModelScope, whileOnScreen, summaryRepository.state.value.toAsleepSignalUiState())
}

private fun SummaryState.toAsleepSignalUiState(): AsleepSignalUiState = when (this) {
    SummaryState.Loading -> AsleepSignalUiState.Loading
    is SummaryState.NoData -> AsleepSignalUiState.Empty
    is SummaryState.Failed -> AsleepSignalUiState.Unreadable
    is SummaryState.Ready -> summary.asleepSignal?.toUiState() ?: AsleepSignalUiState.Unreadable
}

private fun List<AsleepSignal>.toUiState(): AsleepSignalUiState {
    if (isEmpty()) return AsleepSignalUiState.Empty
    // A value that never came gets a row too: that is what we want to know about 2.
    return AsleepSignalUiState.Content(
        values.map { value -> (find { it.value == value } ?: AsleepSignal(value, 0)).toRow() },
    )
}

private fun AsleepSignal.toRow() = AsleepSignalUiState.Row(
    name = when (value) {
        AWAKE -> uiText(Res.string.signal_awake, value)
        ASLEEP -> uiText(Res.string.signal_asleep, value)
        else -> uiText(Res.string.signal_unknown, value)
    },
    details = if (count == 0) {
        uiText(Res.string.signal_never)
    } else {
        uiText(
            Res.string.signal_details,
            countLabel(count),
            heartRateBpm?.let { uiText(Res.string.unit_bpm, it.roundToInt()) } ?: DASH,
            movement?.let { tenthsLabel((it * TENTHS).roundToInt()) } ?: DASH,
        )
    },
)
