package emirkuljanin.one.ring.ui.key

/** Device → "Back up ring key". It never holds the key: the composable reads that from the ticket. */
sealed interface KeyBackupUiState {
    /** The confirm step before the key is shown. */
    data class Ask(
        val isLoading: Boolean = false,
        val problem: String? = null,
    ) : KeyBackupUiState

    /** The key is on offer in the ticket. */
    data object Showing : KeyBackupUiState

    data object Saved : KeyBackupUiState
}
