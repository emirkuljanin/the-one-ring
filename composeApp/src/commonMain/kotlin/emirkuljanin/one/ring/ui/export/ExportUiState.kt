package emirkuljanin.one.ring.ui.export

import emirkuljanin.one.ring.ui.text.UiText

/**
 * Device → "Data export".
 * @param isAvailable false while there's nothing to export; [hint] says why
 * @param result how the last export went, or null
 */
data class ExportUiState(
    val isAvailable: Boolean = false,
    val hint: UiText? = null,
    val isExporting: Boolean = false,
    val result: UiText? = null,
    val resultIsError: Boolean = false,
)
