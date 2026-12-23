package emirkuljanin.one.ring.ui.heart

import emirkuljanin.one.ring.ui.charts.RangeBarsModel
import emirkuljanin.one.ring.ui.components.MetricTrend
import emirkuljanin.one.ring.ui.text.UiText

/** What the Heart screen renders. All values are UI-ready (compose-ui skill). */
sealed interface HeartUiState {
    data object Loading : HeartUiState
    data class Empty(val message: UiText) : HeartUiState
    data class Error(val message: UiText) : HeartUiState
    data class Content(
        /** "Last night", or "Night to Sun 14 Dec" when the newest night isn't today's wake date. */
        val night: UiText,
        val restingHr: MetricTrend,
        val hrv: MetricTrend,
        val today: TodayByHour,
    ) : HeartUiState
}

/** Today's heart rate by the hour, or a [note] that says why there's no chart. */
data class TodayByHour(
    val chart: RangeBarsModel?,
    val note: UiText?,
)
