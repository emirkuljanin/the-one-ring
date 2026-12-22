package emirkuljanin.one.ring.ui.today

import emirkuljanin.one.ring.ui.components.UsualComparison

/** What the Today screen renders. All values are UI-ready strings (compose-ui skill). */
sealed interface TodayUiState {
    data object Loading : TodayUiState

    /** [activity] is there when the ring was worn, but not to sleep yet. */
    data class Empty(
        val message: String,
        val activity: ActivityCard? = null,
    ) : TodayUiState
    data class Error(val message: String) : TodayUiState
    data class Content(
        val lastNight: LastNightCard,
        val recharge: RechargeCard,
        val heart: HeartCard,
        val spo2: Spo2Card,
        val activity: ActivityCard,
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

/** Our own recovery score for the newest night. */
data class RechargeCard(
    /** Which night this is, worded like [LastNightCard.title]. */
    val night: String,
    /** "78", or "—" when there is none: [explanation] says why. */
    val score: String,
    val explanation: String,
    /** What moved it by a point, after rounding, or more. The biggest first. */
    val movers: List<Mover> = emptyList(),
    val notes: List<String> = emptyList(),
)

/** One line of "What moved it": "HRV", "48 ms, −6 ms vs usual" and "−5". */
data class Mover(
    val name: String,
    val detail: String,
    val points: String,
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

/** Today's movement so far. Missing values are "—". */
data class ActivityCard(
    /** "So far today", or what to do when there's nothing yet. */
    val subtitle: String,
    val steps: String,
    val activeKcal: String,
    /** That the numbers are estimates, and for whom. Null without data. */
    val note: String?,
)
