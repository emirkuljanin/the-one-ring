package emirkuljanin.one.ring.ui.status

import emirkuljanin.one.ring.ui.text.UiText

/** Diagnostics → "The ring's asleep signal". */
sealed interface AsleepSignalUiState {
    data object Loading : AsleepSignalUiState

    /** Nothing synced, no such readings yet, or the data can't be read (the other tabs say why). */
    data object Empty : AsleepSignalUiState

    data class Content(val rows: List<Row>) : AsleepSignalUiState

    /** [name] is what the value means ("Asleep (1)"), [details] how often it came and what the ring measured then. */
    data class Row(
        val name: UiText,
        val details: UiText,
    )
}
