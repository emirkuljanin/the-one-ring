package emirkuljanin.one.ring.ui.key

import emirkuljanin.one.ring.ui.text.UiText

/** Device → "Import ring key". The typed key stays in the composable, never here. */
sealed interface KeyImportUiState {
    /** [askReplace]: another key is stored for this ring, so importing needs a second yes. */
    data class Form(
        val problem: UiText? = null,
        val askReplace: Boolean = false,
    ) : KeyImportUiState

    data class Working(val message: UiText) : KeyImportUiState

    data class Done(val serialTail: String) : KeyImportUiState
}
