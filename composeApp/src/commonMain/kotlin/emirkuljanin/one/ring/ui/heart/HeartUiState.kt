package emirkuljanin.one.ring.ui.heart

import emirkuljanin.one.ring.ui.charts.LineModel
import emirkuljanin.one.ring.ui.charts.RangeBarsModel
import emirkuljanin.one.ring.ui.components.UsualComparison

/** What the Heart screen renders. All values are UI-ready strings (compose-ui skill). */
sealed interface HeartUiState {
    data object Loading : HeartUiState
    data class Empty(val message: String) : HeartUiState
    data class Error(val message: String) : HeartUiState
    data class Content(
        /** "Last night", or "Night to Sun 14 Dec" when the newest night isn't today's wake date. */
        val night: String,
        val restingHr: MetricTrend,
        val hrv: MetricTrend,
        val today: TodayByHour,
    ) : HeartUiState
}

/** The newest night's value and the 30 nights up to today. */
data class MetricTrend(
    val latest: UsualComparison,
    /** `null` when none of these nights has a value: [note] says so. */
    val chart: LineModel?,
    val hasBand: Boolean,
    val note: String?,
)

/** Today's heart rate by the hour, or a [note] that says why there's no chart. */
data class TodayByHour(
    val chart: RangeBarsModel?,
    val note: String?,
)
