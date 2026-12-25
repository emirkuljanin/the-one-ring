package emirkuljanin.one.ring.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import emirkuljanin.one.ring.core.RingError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okio.Path.Companion.toPath
import kotlin.time.Duration.Companion.seconds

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
    val userDetails: UserDetailsStore = DataStoreUserDetailsStore(settingsDataStore(settingsDir, "user_details", scope))
    val reminders: ReminderStore = DataStoreReminderStore(settingsDataStore(settingsDir, "reminders", scope))
    val backgroundWakes: BackgroundWakeStore =
        DataStoreBackgroundWakeStore(settingsDataStore(settingsDir, "background_wakes", scope))
}

/**
 * For what the app keeps observing. While the file can't be read this gives [unreadable] and tries again, so a
 * disk problem never crashes a collector. One-off reads and writes use [settingsAccess].
 */
internal fun <T> DataStore<Preferences>.observe(unreadable: T, read: (Preferences) -> T): Flow<T> =
    data.map(read).retryWhen { cause, _ ->
        val again = cause is Exception && cause !is CancellationException
        if (again) {
            emit(unreadable)
            delay(READ_AGAIN_AFTER)
        }
        again
    }

/** A one-off read or write. A disk problem becomes a [RingError], which every caller already handles. */
@Suppress("TooGenericExceptionCaught") // the storage throws different IO exceptions on Android and iOS
internal suspend fun <T> settingsAccess(block: suspend () -> T): T = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    // A fixed message: the original one can contain the path.
    throw RingError.Internal("the app's settings couldn't be read or saved")
}

private val READ_AGAIN_AFTER = 5.seconds

/** One DataStore Preferences file. KMP: the same code runs on Android and iOS. */
internal fun settingsDataStore(settingsDir: String, name: String, scope: CoroutineScope): DataStore<Preferences> =
    RereadingDataStore(
        PreferenceDataStoreFactory.createWithPath(
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
            scope = scope,
            produceFile = { "${settingsDir.trimEnd('/', '\\')}/$name.preferences_pb".toPath() },
        ),
    )

/**
 * Reads again after every write. DataStore 1.1.7 needs that: it raises its version before the new values are in the
 * file, so a collector that starts in between gets the old values as that version, and skips the new ones for good.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class RereadingDataStore(private val store: DataStore<Preferences>) : DataStore<Preferences> {
    private val writes = MutableStateFlow(0)

    override val data: Flow<Preferences> = writes.flatMapLatest { store.data }.distinctUntilChanged()

    /** Not cancellable: a write goes on without its caller, and the reading again has to come after it. */
    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        withContext(NonCancellable) {
            try {
                store.updateData(transform)
            } finally {
                writes.update { it + 1 }
            }
        }
}
