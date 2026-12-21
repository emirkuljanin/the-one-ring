package emirkuljanin.one.ring.ui.status

/** Diagnostics → "Test connection" (docs/product.md). */
sealed interface ConnectionTestUiState {
    data object Idle : ConnectionTestUiState

    data object Running : ConnectionTestUiState

    /** [isError] false covers success and expected answers (a ring that belongs to another app). */
    data class Done(
        val message: String,
        val isError: Boolean,
    ) : ConnectionTestUiState
}
