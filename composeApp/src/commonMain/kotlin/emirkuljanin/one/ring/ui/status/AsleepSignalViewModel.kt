package emirkuljanin.one.ring.ui.status

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.data.AsleepSignalRepository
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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlin.math.roundToInt

private const val AWAKE = 0
private const val ASLEEP = 1

/** The ring never sends another value: the decoder in the Rust core drops those. */
private val values = 0..2

private const val TENTHS = 10

/**
 * Diagnostics → "The ring's asleep signal": how often the ring sent each value. Counting reads all the data, so it only
 * runs while the card is on screen: when Diagnostics opens, and again when the shared summary is new, as after a sync.
 *
 * @param isDemo the current data source, which the counts are read from. Made-up counts never pass for real ones.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AsleepSignalViewModel(
    summaryRepository: SummaryRepository,
    private val asleepSignalRepository: AsleepSignalRepository,
    private val isDemo: () -> Boolean?,
) : ViewModel() {
    private data class Counted(
        val fromDemo: Boolean,
        val shown: AsleepSignalUiState,
    )

    /** The last counts stay until the new ones are there. */
    private val counted: StateFlow<Counted?> = summaryRepository.state.transformLatest { summary ->
        if (summary !is SummaryState.Ready || !summary.isCurrent()) return@transformLatest
        val counts = asleepSignalRepository.counts()
        // Cancelling doesn't stop Rust. A newer summary drops this answer, and so does a switch to the other source.
        currentCoroutineContext().ensureActive()
        if (summary.isCurrent()) emit(Counted(summary.fromDemo, counts.toUiState()))
    }.stateIn(viewModelScope, whileOnScreen, null)

    val state: StateFlow<AsleepSignalUiState> = combine(summaryRepository.state, counted, ::show)
        .stateIn(viewModelScope, whileOnScreen, show(summaryRepository.state.value, last = null))

    private fun show(summary: SummaryState, last: Counted?): AsleepSignalUiState = when (summary) {
        SummaryState.Loading -> AsleepSignalUiState.Loading
        is SummaryState.NoData -> AsleepSignalUiState.Empty
        is SummaryState.Failed -> AsleepSignalUiState.Unreadable
        is SummaryState.Ready -> last?.takeIf { it.fromDemo == summary.fromDemo }?.shown ?: AsleepSignalUiState.Loading
    }

    /** The switch flips before the summary is reloaded. The counts are always read from the current source. */
    private fun SummaryState.Ready.isCurrent() = fromDemo == isDemo()
}

private fun Result<List<AsleepSignal>>.toUiState(): AsleepSignalUiState =
    fold(onSuccess = { it.toUiState() }, onFailure = { AsleepSignalUiState.Unreadable })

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
