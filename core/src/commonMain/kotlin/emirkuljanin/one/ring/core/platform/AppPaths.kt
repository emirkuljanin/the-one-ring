package emirkuljanin.one.ring.core.platform

/**
 * Where the app keeps its files, injected by the platform entry point rather than
 * `expect`ed (docs/adr/0003):
 * - Android: `OneRingApplication` builds it from `filesDir` and `cacheDir`.
 * - iOS: `MainViewController` builds it from Application Support and Caches.
 *
 * @property dbPath the Rust-owned SQLite database (`ring.db`). Kotlin never opens it.
 * @property settingsDir the directory for DataStore files (`PairedRingStore`, `SyncStatusStore`, `UserDetailsStore`).
 * @property cacheDir the directory for temporary files (for example a data export before it's saved).
 */
data class AppPaths(
    val dbPath: String,
    val settingsDir: String,
    val cacheDir: String,
)
