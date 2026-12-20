package emirkuljanin.one.ring.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CoroutineScope
import okio.Path.Companion.toPath

/**
 * The app's settings stores, each in its own DataStore Preferences file under
 * `AppPaths.settingsDir`. DataStore allows one instance per file per process, so the
 * app-scoped `AppContainer` creates this once. DataStore stays an implementation detail of
 * `:core`: callers only see the store interfaces.
 *
 * A corrupt file is replaced with empty settings instead of failing every read. For the paired
 * ring that means "not paired" until the ring is linked again, which is safe: the key itself
 * stays in `KeyVault` under the ring's serial, and nothing here is the only copy of anything.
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
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        scope = scope,
        produceFile = { "${settingsDir.trimEnd('/', '\\')}/$name.preferences_pb".toPath() },
    )
