package emirkuljanin.one.ring.ui.today

import emirkuljanin.one.ring.ui.components.NO_NIGHTS_YET
import emirkuljanin.one.ring.ui.components.UsualComparison

/** Synthetic UiStates for previews and screenshot checks. Never real data. */
internal object TodayPreviewData {
    private val activity = ActivityCard(
        subtitle = "So far today",
        steps = "5,200",
        activeKcal = "420 kcal",
        note = "Estimated, with calories for a man of 75 kg",
    )

    val loading: TodayUiState = TodayUiState.Loading
    val empty: TodayUiState = TodayUiState.Empty("Not paired yet: pair your ring on the Device tab")
    val error: TodayUiState = TodayUiState.Error("couldn't decode the summary")
    val content: TodayUiState = TodayUiState.Content(
        LastNightCard(
            title = "Last night",
            asleep = "6 h 20 min",
            inBed = "6 h 53 min",
            efficiency = "92 %",
        ),
        RechargeCard(
            night = "Last night",
            score = "71",
            explanation = "How recovered you are, out of 100. With enough sleep and the rest at your usual it's 83",
            movers = listOf(
                Mover("Resting HR", "56 bpm, +4 bpm vs usual", "−8"),
                Mover("Time asleep", "6 h 20 min of 7 h 45 min needed", "−4"),
                Mover("Skin temperature", "+0.3 °C vs usual", "−3"),
                Mover("HRV", "52 ms, +3 ms vs usual", "+3"),
            ),
        ),
        HeartCard(
            night = "Last night",
            restingHr = UsualComparison("56 bpm", "+4 bpm vs usual"),
            hrv = UsualComparison("52 ms", "+3 ms vs usual"),
        ),
        Spo2Card(night = "Last night", average = UsualComparison("96 %", "−1 % vs usual")),
        activity,
    )

    /** The first scores, from few nights and without two of the measurements. */
    val firstScore: RechargeCard = RechargeCard(
        night = "Night to Fri 18 Dec",
        score = "82",
        explanation = "How recovered you are, out of 100. With enough sleep and the rest at your usual it's 81",
        movers = listOf(Mover("HRV", "52 ms, +3 ms vs usual", "+1")),
        notes = listOf(
            "Left out, for lack of data: Skin temperature, Breathing rate",
            "Low confidence: it gets better with more nights and more measurements",
        ),
    )
    val noScore: RechargeCard = RechargeCard("Last night", "—", "Not enough nights yet (3/5)")

    /** Worn during the day, but no night yet. */
    val activityBeforeTheFirstNight: TodayUiState = TodayUiState.Empty(NO_NIGHTS_YET, activity)
}
