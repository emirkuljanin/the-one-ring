package emirkuljanin.one.ring.ui.today

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.ui.components.Mover
import emirkuljanin.one.ring.ui.components.NO_NIGHTS_YET
import emirkuljanin.one.ring.ui.components.ScoreCard
import emirkuljanin.one.ring.ui.components.UsualComparison
import emirkuljanin.one.ring.ui.components.message
import emirkuljanin.one.ring.ui.components.whileReading
import emirkuljanin.one.ring.ui.text.asUiText
import kotlinx.datetime.LocalDate

/** Synthetic UiStates for previews and screenshot checks. Never real data. */
internal object TodayPreviewData {
    private val activity = ActivityCard(
        subtitle = "So far today".asUiText(),
        steps = "5,200".asUiText(),
        activeKcal = "420 kcal".asUiText(),
        note = "Estimated, with calories for a man of 75 kg".asUiText(),
    )

    private val motion = MotionCard(
        day = LocalDate(2026, 12, 17),
        score = ScoreCard(
            title = "Motion".asUiText(),
            date = "Yesterday".asUiText(),
            score = "81".asUiText(),
            explanation = (
                "How active you were, out of 100. " +
                    "With everything at your usual it's 75"
                ).asUiText(),
            notes = listOf("The Activity tab says what moved it".asUiText()),
        ),
    )

    val loading: TodayUiState = TodayUiState.Loading
    val empty: TodayUiState = TodayUiState.Empty(NoDataReason.NotPaired.message())
    val error: TodayUiState = TodayUiState.Error(RingError.Query("couldn't decode the summary").whileReading())
    val content: TodayUiState.Content = TodayUiState.Content(
        LastNightCard(
            title = "Last night".asUiText(),
            asleep = "6 h 20 min".asUiText(),
            inBed = "6 h 53 min".asUiText(),
            efficiency = "92 %".asUiText(),
        ),
        ScoreCard(
            title = "Rest".asUiText(),
            date = "Last night".asUiText(),
            score = "79".asUiText(),
            explanation = (
                "How good your sleep was, out of 100. " +
                    "With enough sleep and everything else at your usual it's 85"
                ).asUiText(),
            notes = listOf("The Sleep tab says what moved it".asUiText()),
        ),
        ScoreCard(
            title = "Recharge".asUiText(),
            date = "Last night".asUiText(),
            score = "71".asUiText(),
            explanation = (
                "How recovered you are, out of 100. " +
                    "With enough sleep and everything else at your usual it's 83"
                ).asUiText(),
            movers = listOf(
                Mover("Resting HR".asUiText(), "56 bpm, +4 bpm vs usual".asUiText(), "−8"),
                Mover("Time asleep".asUiText(), "6 h 20 min of 7 h 45 min needed".asUiText(), "−4"),
                Mover("Skin temperature".asUiText(), "+0.3 °C vs usual".asUiText(), "−3"),
                Mover("HRV".asUiText(), "52 ms, +3 ms vs usual".asUiText(), "+3"),
            ),
        ),
        HeartCard(
            night = "Last night".asUiText(),
            restingHr = UsualComparison("56 bpm".asUiText(), "+4 bpm vs usual".asUiText()),
            hrv = UsualComparison("52 ms".asUiText(), "+3 ms vs usual".asUiText()),
        ),
        Spo2Card(
            night = "Last night".asUiText(),
            average = UsualComparison("96 %".asUiText(), "−1 % vs usual".asUiText()),
        ),
        activity,
        motion,
    )

    /** The ring sent no sleep stages for last night. */
    val estimatedNight: TodayUiState =
        content.copy(lastNight = content.lastNight.copy(note = "Estimated".asUiText()))

    /** The first scores, from few nights and without two of the measurements. */
    val firstScore: ScoreCard = ScoreCard(
        title = "Recharge".asUiText(),
        date = "Night to Fri 18 Dec".asUiText(),
        score = "82".asUiText(),
        explanation = (
            "How recovered you are, out of 100. " +
                "With enough sleep and everything else at your usual it's 81"
            ).asUiText(),
        movers = listOf(Mover("HRV".asUiText(), "52 ms, +3 ms vs usual".asUiText(), "+1")),
        notes = listOf(
            "Left out, for lack of data: Skin temperature, Breathing rate".asUiText(),
            "Low confidence: there were few nights or measurements to go by".asUiText(),
        ),
    )
    val noScore: ScoreCard = ScoreCard(
        title = "Recharge".asUiText(),
        date = "Last night".asUiText(),
        score = "—".asUiText(),
        explanation = "Not enough nights yet (3/5)".asUiText(),
    )

    /** Worn during the day, but no night yet. */
    val activityBeforeTheFirstNight: TodayUiState = TodayUiState.Empty(NO_NIGHTS_YET, activity, motion)
}
