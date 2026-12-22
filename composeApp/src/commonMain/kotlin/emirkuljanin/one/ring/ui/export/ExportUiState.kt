package emirkuljanin.one.ring.ui.export

/**
 * Device → "Data export".
 * @param isAvailable false while there's nothing to export; [hint] says why
 * @param result how the last export went, or null
 */
data class ExportUiState(
    val isAvailable: Boolean = false,
    val hint: String? = null,
    val isExporting: Boolean = false,
    val result: String? = null,
    val resultIsError: Boolean = false,
)
