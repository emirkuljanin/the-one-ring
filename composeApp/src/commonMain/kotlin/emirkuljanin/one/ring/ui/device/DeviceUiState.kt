package emirkuljanin.one.ring.ui.device

/** What the Device tab shows. Sections arrive with their features (docs/product.md → Device). */
data class DeviceUiState(
    val isDemo: Boolean,
    val sync: SyncCard,
)

/**
 * The Sync section: a button, the running stage, the last sync time and the last result.
 * @param progress e.g. "Downloading · 120 events", only while syncing
 * @param lastSync e.g. "06:00 · 3 h ago", or "Never"
 * @param result the last run's outcome in words, or null before the first run
 * @param notice a short answer to the last tap that didn't start a sync (the link was busy), or null
 */
data class SyncCard(
    val isSyncing: Boolean,
    val progress: String?,
    val lastSync: String,
    val result: String?,
    val resultIsError: Boolean,
    val notice: String? = null,
)
