package emirkuljanin.one.ring.ui.details

import emirkuljanin.one.ring.core.domain.model.Sex

/** Synthetic UiStates for previews and screenshot checks. Never real data. */
internal object DetailsPreviewData {
    val empty: DetailsUiState = DetailsUiState.Form()
    val stored: DetailsUiState = DetailsUiState.Form("72.5", "1985", Sex.Unspecified, isStored = true)
    val problems: DetailsUiState = DetailsUiState.Form(
        weight = "725",
        birthYear = "85",
        sex = Sex.Female,
        weightProblem = "Between 30 and 250 kg",
        birthYearProblem = "Between 1916 and 2016",
        problem = "Couldn't save your details: try again",
    )
}
