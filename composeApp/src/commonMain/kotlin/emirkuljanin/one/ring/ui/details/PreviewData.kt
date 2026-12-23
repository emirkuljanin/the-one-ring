package emirkuljanin.one.ring.ui.details

import emirkuljanin.one.ring.core.domain.model.Sex
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.details_not_saved
import emirkuljanin.one.ring.ui.resources.details_weight_range
import emirkuljanin.one.ring.ui.resources.details_year_range
import emirkuljanin.one.ring.ui.text.uiText

/** Synthetic UiStates for previews and screenshot checks. Never real data. */
internal object DetailsPreviewData {
    val empty: DetailsUiState = DetailsUiState.Form()
    val stored: DetailsUiState = DetailsUiState.Form("72.5", "1985", Sex.Unspecified, isStored = true)
    val problems: DetailsUiState = DetailsUiState.Form(
        weight = "725",
        birthYear = "85",
        sex = Sex.Female,
        weightProblem = uiText(Res.string.details_weight_range, 30, 250),
        birthYearProblem = uiText(Res.string.details_year_range, 1916, 2016),
        problem = uiText(Res.string.details_not_saved),
    )
}
