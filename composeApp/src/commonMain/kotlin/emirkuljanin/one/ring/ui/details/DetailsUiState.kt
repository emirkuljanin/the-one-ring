package emirkuljanin.one.ring.ui.details

import emirkuljanin.one.ring.core.domain.model.Sex
import emirkuljanin.one.ring.ui.text.UiText

/** Device → "Your details": who the calories are for. */
sealed interface DetailsUiState {
    data object Loading : DetailsUiState

    /**
     * What is typed so far.
     * @param problem reading or saving failed
     * @param isStored details were saved before, so they can be removed
     */
    data class Form(
        val weight: String = "",
        val birthYear: String = "",
        val sex: Sex? = null,
        val weightProblem: UiText? = null,
        val birthYearProblem: UiText? = null,
        val problem: UiText? = null,
        val isStored: Boolean = false,
        val isSaving: Boolean = false,
    ) : DetailsUiState {
        val canSave: Boolean get() = weight.isNotBlank() && birthYear.isNotBlank() && sex != null && !isSaving

        override fun toString(): String = "Form(redacted)"
    }

    /** Saved or removed: the screen closes. */
    data object Done : DetailsUiState
}
