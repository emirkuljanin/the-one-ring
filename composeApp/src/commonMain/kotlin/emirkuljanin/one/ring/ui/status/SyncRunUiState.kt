package emirkuljanin.one.ring.ui.status

import emirkuljanin.one.ring.ui.text.UiText

/** Diagnostics → "Last sync run": the newest record in `SyncStatusStore`, background runs included. */
sealed interface SyncRunUiState {
    data object Loading : SyncRunUiState

    /** No run on record, or the record can't be read. */
    data object Empty : SyncRunUiState

    /** [title] is who asked and when ("Background · 14:05 · 3 h ago"), [outcome] how it ended. */
    data class Content(
        val title: UiText,
        val outcome: UiText,
    ) : SyncRunUiState
}
