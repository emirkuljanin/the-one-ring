package emirkuljanin.one.ring.ui.spo2

import emirkuljanin.one.ring.ui.charts.CurveModel
import emirkuljanin.one.ring.ui.components.MetricTrend

/** What the SpO2 screen renders. All values are UI-ready (compose-ui skill). */
sealed interface Spo2UiState {
    data object Loading : Spo2UiState
    data class Empty(val message: String) : Spo2UiState
    data class Error(val message: String) : Spo2UiState
    data class Content(
        /** "Last night", or "Night to Sun 14 Dec" when the newest night isn't today's wake date. */
        val night: String,
        val average: String,
        /** "Average · +1 % vs usual". */
        val comparison: String,
        /** `null` when the night has no curve: [curveNote] says why. */
        val curve: CurveModel?,
        val curveNote: String?,
        val trend: MetricTrend,
    ) : Spo2UiState
}
