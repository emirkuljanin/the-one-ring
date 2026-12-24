package emirkuljanin.one.ring.ui.status

import emirkuljanin.one.ring.ui.text.UiText

/** Diagnostics → "Last sync run": what `SyncStatusStore` has on record. */
sealed interface SyncRunUiState {
    data object Loading : SyncRunUiState

    /** No run on record, or the record can't be read. */
    data object Empty : SyncRunUiState

    /**
     * @property last the newest run, whoever asked for it
     * @property background the newest background run, or null if there's none on record
     * @property failedBackground the newest background run that failed, unless [background] is that one
     */
    data class Content(
        val last: Run,
        val background: Run? = null,
        val failedBackground: Run? = null,
    ) : SyncRunUiState

    /** [title] is when, with who asked for [Content.last] ("Background · 14:05 · 3 h ago"), [outcome] how it ended. */
    data class Run(
        val title: UiText,
        val outcome: UiText,
    )
}
