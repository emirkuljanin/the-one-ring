package emirkuljanin.one.ring.ui.device

import emirkuljanin.one.ring.ui.text.UiText

/** What the Device tab shows. Sections arrive with their features (docs/product.md → Device). */
data class DeviceUiState(
    val isDemo: Boolean,
    val sync: SyncCard,
    val ring: RingCard = RingCard(),
)

/**
 * The "Pair ring" and "Ring key" sections.
 * @param serialTail the linked ring as "…1234", or null when this phone isn't linked to one
 * @param needsBackup a new key was installed and the user hasn't confirmed saving it yet
 */
data class RingCard(
    val serialTail: String? = null,
    val needsBackup: Boolean = false,
)

/**
 * The Sync section: a button, the running stage, the last sync time and the last result.
 * @param progress e.g. "Downloading · events: 120", only while syncing
 * @param lastSync e.g. "06:00 · 3 h ago", or "Never"
 * @param result the last run's outcome in words, or null before the first run
 * @param notice a short answer to a tap that did nothing (the link was busy, a setting wasn't saved), or null
 */
data class SyncCard(
    val isSyncing: Boolean,
    val progress: UiText?,
    val lastSync: UiText,
    val result: UiText?,
    val resultIsError: Boolean,
    val notice: UiText? = null,
)
