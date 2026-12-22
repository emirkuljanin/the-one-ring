package emirkuljanin.one.ring.ui.key

/** Device → "Import ring key". The typed key stays in the composable, never here. */
sealed interface KeyImportUiState {
    /** [askReplace]: another key is stored for this ring, so importing needs a second yes. */
    data class Form(
        val problem: String? = null,
        val askReplace: Boolean = false,
    ) : KeyImportUiState

    data class Working(val message: String) : KeyImportUiState

    data class Done(val serialTail: String) : KeyImportUiState
}
