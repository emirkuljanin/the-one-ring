package emirkuljanin.one.ring.ui.ring

import emirkuljanin.one.ring.ui.charts.CurveModel
import emirkuljanin.one.ring.ui.text.UiText

/** What the Device tab's "Ring and battery" card renders. All values are UI-ready (compose-ui skill). */
sealed interface RingStatusUiState {
    data object Loading : RingStatusUiState
    data class Empty(val message: UiText) : RingStatusUiState
    data class Error(val message: UiText) : RingStatusUiState
    data class Content(
        /** `null` when the ring hasn't logged a level yet. */
        val battery: BatteryStatus?,
        /** "…1234". */
        val serial: UiText,
        val firmware: UiText,
        val storedEvents: UiText,
    ) : RingStatusUiState
}

/**
 * @param level "63 %"
 * @param recorded "14:05 · 3 h ago", or that nobody knows when
 * @param isStale the reading is old or of unknown age, so the ring may well be at another level by now
 * @param history `null` with fewer than two readings
 */
data class BatteryStatus(
    val level: UiText,
    val recorded: UiText,
    val isStale: Boolean,
    val history: CurveModel?,
)
