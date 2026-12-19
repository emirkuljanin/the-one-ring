package emirkuljanin.one.ring.ui.status

/**
 * What the status screen renders: one immutable state per screen, in the four-state shape
 * every screen uses (Loading | Empty | Error | Content). This screen never has an Empty
 * state, because the core is either reachable or not.
 */
sealed interface CoreStatusUiState {
    data object Loading : CoreStatusUiState
    data class Content(
        val coreVersion: String,
        val platform: String,
    ) : CoreStatusUiState
    data class Error(val message: String) : CoreStatusUiState
}
