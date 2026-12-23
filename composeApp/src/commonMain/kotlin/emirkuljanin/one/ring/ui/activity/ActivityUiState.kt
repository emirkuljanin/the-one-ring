package emirkuljanin.one.ring.ui.activity

import emirkuljanin.one.ring.ui.charts.BarsModel
import emirkuljanin.one.ring.ui.components.DayPicker
import emirkuljanin.one.ring.ui.components.ScoreCard
import emirkuljanin.one.ring.ui.text.UiText
import kotlinx.datetime.LocalDate

/** What the Activity screen renders. All values are UI-ready (compose-ui skill). */
sealed interface ActivityUiState {
    data object Loading : ActivityUiState
    data class Empty(val message: UiText) : ActivityUiState
    data class Error(val message: UiText) : ActivityUiState
    data class Content(
        val picker: DayPicker,
        val day: DayDetails,
        /** Our Motion score of the chosen day. */
        val motion: ScoreCard,
        val trend: StepsTrend,
    ) : ActivityUiState
}

/** The chosen day. Missing values are "—". */
data class DayDetails(
    val steps: UiText,
    val activeKcal: UiText,
    val totalKcal: UiText,
    val distance: UiText,
    /** Says that there's no data, or how the numbers were made. */
    val note: UiText,
    /** Movement by the hour. `null` when there is none. */
    val byHour: BarsModel?,
)

/** Steps per day. [emptyNote] replaces the chart when no day has any. */
data class StepsTrend(
    val dates: List<LocalDate>,
    val bars: BarsModel,
    val emptyNote: UiText?,
)
