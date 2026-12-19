package emirkuljanin.one.ring.ui.today

/** Synthetic UiStates for previews and screenshot checks. Never real data. */
internal object TodayPreviewData {
    val loading: TodayUiState = TodayUiState.Loading
    val empty: TodayUiState = TodayUiState.Empty("Not paired yet: pair your ring on the Device tab")
    val error: TodayUiState = TodayUiState.Error("couldn't decode the summary")
    val content: TodayUiState = TodayUiState.Content(
        LastNightCard(
            title = "Last night",
            asleep = "7 h 12 min",
            inBed = "7 h 48 min",
            efficiency = "92 %",
            restingHr = "52 bpm",
            hrv = "48 ms",
        ),
    )
}
