package emirkuljanin.one.ring.ui.today

import emirkuljanin.one.ring.ui.components.ScoreCard
import emirkuljanin.one.ring.ui.components.UsualComparison
import emirkuljanin.one.ring.ui.text.UiText
import kotlinx.datetime.LocalDate

/** What the Today screen renders. All values are UI-ready (compose-ui skill). */
sealed interface TodayUiState {
    data object Loading : TodayUiState

    /** [activity] is there when the ring was worn, but not to sleep yet. [motion] is as in [Content]. */
    data class Empty(
        val message: UiText,
        val activity: ActivityCard? = null,
        val motion: MotionCard? = null,
    ) : TodayUiState
    data class Error(val message: UiText) : TodayUiState
    data class Content(
        val lastNight: LastNightCard,
        /** Without what moved it: the Sleep tab has that. */
        val rest: ScoreCard,
        val recharge: ScoreCard,
        val heart: HeartCard,
        val spo2: Spo2Card,
        val activity: ActivityCard,
        /** For the newest day that is over, short like [rest]. `null` before the first one. */
        val motion: MotionCard?,
    ) : TodayUiState
}

/** Our Motion score, and the [day] it is about: that is the one to open on the Activity tab. */
data class MotionCard(
    val day: LocalDate,
    val score: ScoreCard,
)

/** The "last night" summary card. Missing values are "—". */
data class LastNightCard(
    /** "Last night", or "Night to Sun 14 Dec" when the newest night isn't today's wake date. */
    val title: UiText,
    val asleep: UiText,
    val inBed: UiText,
    val efficiency: UiText,
    /** That the sleep stages, and so the time asleep, are an estimate. */
    val note: UiText? = null,
)

/** The newest night's resting heart rate and HRV against what's usual for the user. */
data class HeartCard(
    /** Which night this is, worded like [LastNightCard.title]. */
    val night: UiText,
    val restingHr: UsualComparison,
    val hrv: UsualComparison,
)

/** The newest night's average SpO2. */
data class Spo2Card(
    /** Which night this is, worded like [LastNightCard.title]. */
    val night: UiText,
    val average: UsualComparison,
)

/** Today's movement so far. Missing values are "—". */
data class ActivityCard(
    /** "So far today", or what to do when there's nothing yet. */
    val subtitle: UiText,
    val steps: UiText,
    val activeKcal: UiText,
    /** That the numbers are estimates, and for whom. Null without data. */
    val note: UiText?,
)
