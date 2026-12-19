package emirkuljanin.one.ring.ui.today

/** What the Today screen renders. All values are UI-ready strings (compose-ui skill). */
sealed interface TodayUiState {
    data object Loading : TodayUiState
    data class Empty(val message: String) : TodayUiState
    data class Error(val message: String) : TodayUiState
    data class Content(val lastNight: LastNightCard) : TodayUiState
}

/** The "last night" summary card. Missing values are "—". */
data class LastNightCard(
    /** "Last night", or "Night to Sun 14 Dec" when the newest night isn't today's wake date. */
    val title: String,
    val asleep: String,
    val inBed: String,
    val efficiency: String,
    val restingHr: String,
    val hrv: String,
)
