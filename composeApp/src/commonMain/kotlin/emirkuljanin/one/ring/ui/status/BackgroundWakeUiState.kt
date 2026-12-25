package emirkuljanin.one.ring.ui.status

import emirkuljanin.one.ring.ui.text.UiText

/** Diagnostics → "Background sync on this iPhone": what may keep iOS from running one. */
sealed interface BackgroundWakeUiState {
    /** Not read yet, or not an iPhone. */
    data object Hidden : BackgroundWakeUiState

    /**
     * @property setting whether the iPhone lets the app run by itself
     * @property isBlocked [setting] stops it, so it stands out
     * @property request when the app last asked iOS for a run, and what iOS said
     * @property lastRun when iOS last started one
     */
    data class Content(
        val setting: UiText,
        val isBlocked: Boolean,
        val request: List<UiText>,
        val lastRun: UiText,
    ) : BackgroundWakeUiState
}
