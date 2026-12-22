package emirkuljanin.one.ring.ui.today

import emirkuljanin.one.ring.ui.components.UsualComparison

/** What the Today screen renders. All values are UI-ready strings (compose-ui skill). */
sealed interface TodayUiState {
    data object Loading : TodayUiState
    data class Empty(val message: String) : TodayUiState
    data class Error(val message: String) : TodayUiState
    data class Content(
        val lastNight: LastNightCard,
        val heart: HeartCard,
        val spo2: Spo2Card,
    ) : TodayUiState
}

/** The "last night" summary card. Missing values are "—". */
data class LastNightCard(
    /** "Last night", or "Night to Sun 14 Dec" when the newest night isn't today's wake date. */
    val title: String,
    val asleep: String,
    val inBed: String,
    val efficiency: String,
)

/** The newest night's resting heart rate and HRV against what's usual for the user. */
data class HeartCard(
    /** Which night this is, worded like [LastNightCard.title]. */
    val night: String,
    val restingHr: UsualComparison,
    val hrv: UsualComparison,
)

/** The newest night's average SpO2. */
data class Spo2Card(
    /** Which night this is, worded like [LastNightCard.title]. */
    val night: String,
    val average: UsualComparison,
)
