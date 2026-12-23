package emirkuljanin.one.ring.ui.status

import emirkuljanin.one.ring.ui.text.UiText

/** Diagnostics → "Test connection" (docs/product.md). */
sealed interface ConnectionTestUiState {
    data object Idle : ConnectionTestUiState

    data object Running : ConnectionTestUiState

    /** [isError] false covers success and expected answers (a ring that belongs to another app). */
    data class Done(
        val message: UiText,
        val isError: Boolean,
    ) : ConnectionTestUiState
}
