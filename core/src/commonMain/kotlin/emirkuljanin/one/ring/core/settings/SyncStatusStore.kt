package emirkuljanin.one.ring.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * The last sync run, kept across restarts for Device → Diagnostics (docs/product.md →
 * Background sync). [trigger] is "Manual" or "Background"; [outcome] is a short text such as
 * "Synced 240 events" or "Failed: …" (never the key).
 */
@OptIn(ExperimentalTime::class)
data class SyncRecord(
    val at: Instant,
    val trigger: String,
    val outcome: String,
)

interface SyncStatusStore {
    val last: Flow<SyncRecord?>

    suspend fun record(record: SyncRecord)
}

/** [SyncStatusStore] in a DataStore Preferences file. */
@OptIn(ExperimentalTime::class)
internal class DataStoreSyncStatusStore(private val store: DataStore<Preferences>) : SyncStatusStore {
    override val last: Flow<SyncRecord?> = store.observe().map { prefs ->
        val at = prefs[AT] ?: return@map null
        SyncRecord(Instant.fromEpochSeconds(at), prefs[TRIGGER].orEmpty(), prefs[OUTCOME].orEmpty())
    }

    override suspend fun record(record: SyncRecord) {
        store.edit {
            it[AT] = record.at.epochSeconds
            it[TRIGGER] = record.trigger
            it[OUTCOME] = record.outcome
        }
    }

    private companion object {
        val AT = longPreferencesKey("last_at_unix")
        val TRIGGER = stringPreferencesKey("last_trigger")
        val OUTCOME = stringPreferencesKey("last_outcome")
    }
}
