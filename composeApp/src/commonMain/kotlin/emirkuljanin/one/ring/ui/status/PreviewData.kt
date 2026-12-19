package emirkuljanin.one.ring.ui.status

/** Synthetic UiStates for previews and screenshot checks. Never real data. */
internal object CoreStatusPreviewData {
    val loading: CoreStatusUiState = CoreStatusUiState.Loading
    val content: CoreStatusUiState = CoreStatusUiState.Content(
        coreVersion = "ring-bridge 0.1.0",
        platform = "Android 16 (API 36)",
    )
    val error: CoreStatusUiState = CoreStatusUiState.Error(message = "native library missing")
}
