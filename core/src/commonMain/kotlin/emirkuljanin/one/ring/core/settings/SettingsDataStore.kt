package emirkuljanin.one.ring.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import okio.Path.Companion.toPath

/**
 * The app's settings stores, each in its own DataStore Preferences file under
 * `AppPaths.settingsDir`. DataStore allows one instance per file per process, so the
 * app-scoped `AppContainer` creates this once. DataStore stays an implementation detail of
 * `:core`: callers only see the store interfaces.
 */
class SettingsStores(
    settingsDir: String,
    scope: CoroutineScope,
) {
    val pairedRing: PairedRingStore = DataStorePairedRingStore(settingsDataStore(settingsDir, "paired_ring", scope))
    val syncStatus: SyncStatusStore = DataStoreSyncStatusStore(settingsDataStore(settingsDir, "sync_status", scope))
}

/** One DataStore Preferences file. KMP: the same code runs on Android and iOS. */
internal fun settingsDataStore(settingsDir: String, name: String, scope: CoroutineScope): DataStore<Preferences> =
    PreferenceDataStoreFactory.createWithPath(
        scope = scope,
        produceFile = { "${settingsDir.trimEnd('/', '\\')}/$name.preferences_pb".toPath() },
    )
