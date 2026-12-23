package emirkuljanin.one.ring.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * The last sync run, kept across restarts for Device → Diagnostics (docs/product.md →
 * Background sync). [trigger] is a `SyncTrigger.label`; [outcome] is a short text such as
 * "Synced 240 events" or "Failed: …" (never the key).
 *
 * @property ringSynced the real ring (not demo data) was synced to the end.
 */
@OptIn(ExperimentalTime::class)
data class SyncRecord(
    val at: Instant,
    val trigger: String,
    val outcome: String,
    val ringSynced: Boolean = false,
)

interface SyncStatusStore {
    val last: Flow<SyncRecord?>

    /**
     * When the ring was last synced **to the end**, or null if never. The database's own `last_sync_unix` can't
     * say that: it moves with every batch, so also in a sync that broke off.
     */
    val lastRingSyncAt: Flow<Instant?>

    suspend fun record(record: SyncRecord)
}

/** [SyncStatusStore] in a DataStore Preferences file. */
@OptIn(ExperimentalTime::class)
internal class DataStoreSyncStatusStore(private val store: DataStore<Preferences>) : SyncStatusStore {
    override val last: Flow<SyncRecord?> = store.observe(unreadable = null) { prefs ->
        val at = prefs[AT] ?: return@observe null
        SyncRecord(
            at = Instant.fromEpochSeconds(at),
            trigger = prefs[TRIGGER].orEmpty(),
            outcome = prefs[OUTCOME].orEmpty(),
            ringSynced = prefs[RING_SYNCED] == true,
        )
    }

    override val lastRingSyncAt: Flow<Instant?> = store.observe(unreadable = null) { prefs ->
        prefs[RING_AT]?.let(Instant::fromEpochSeconds)
    }

    override suspend fun record(record: SyncRecord) {
        store.edit {
            it[AT] = record.at.epochSeconds
            it[TRIGGER] = record.trigger
            it[OUTCOME] = record.outcome
            it[RING_SYNCED] = record.ringSynced
            if (record.ringSynced) it[RING_AT] = record.at.epochSeconds
        }
    }

    private companion object {
        val AT = longPreferencesKey("last_at_unix")
        val TRIGGER = stringPreferencesKey("last_trigger")
        val OUTCOME = stringPreferencesKey("last_outcome")
        val RING_SYNCED = booleanPreferencesKey("last_ring_synced")
        val RING_AT = longPreferencesKey("last_ring_sync_unix")
    }
}
