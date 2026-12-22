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
            asleep = "7 h 12 min",
            inBed = "7 h 48 min",
            efficiency = "92 %",
        ),
        HeartCard(
            night = "Last night",
            restingHr = UsualComparison("52 bpm", "+2 bpm vs usual"),
            hrv = UsualComparison("48 ms", "Same as usual"),
        ),
        Spo2Card(night = "Last night", average = UsualComparison("96 %", "−1 % vs usual")),
        activity,
    )

    /** Worn during the day, but no night yet. */
    val activityBeforeTheFirstNight: TodayUiState = TodayUiState.Empty(NO_NIGHTS_YET, activity)
}
