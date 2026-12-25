package emirkuljanin.one.ring.ui.status

import emirkuljanin.one.ring.ui.text.UiText

/** Diagnostics → "The ring's asleep signal". */
sealed interface AsleepSignalUiState {
    data object Loading : AsleepSignalUiState

    /** Nothing synced, or no such readings yet. */
    data object Empty : AsleepSignalUiState

    /** Not the same as no readings. When only the counting failed, no other screen says so. */
    data object Unreadable : AsleepSignalUiState

    data class Content(val rows: List<Row>) : AsleepSignalUiState

    /** [name] is what the value means ("Asleep (1)"), [details] how often it came and what the ring measured then. */
    data class Row(
        val name: UiText,
        val details: UiText,
    )
}
