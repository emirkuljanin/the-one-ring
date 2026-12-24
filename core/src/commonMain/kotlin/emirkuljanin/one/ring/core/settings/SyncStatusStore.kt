package emirkuljanin.one.ring.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * The last sync run, kept across restarts for Device → Diagnostics (docs/product.md →
 * Background sync). No words: the screen has those, in the language of the moment (ADR 0010).
 *
 * @property ringSynced the real ring (not demo data) was synced to the end.
 */
@OptIn(ExperimentalTime::class)
data class SyncRecord(
    val at: Instant,
    val trigger: SyncTrigger,
    val result: SyncRunResult,
    val ringSynced: Boolean = false,
)

/** Who asked for a sync. Stored by name, so renaming one makes older records unreadable. */
enum class SyncTrigger {
    /** The button and pull-to-refresh. */
    Manual,

    /** The app was opened (`OpenSync`). */
    AppOpened,

    /** Nobody asked: Android's worker, or iOS's background refresh. */
    Background,
}

/**
 * How a run ended.
 * @param events only for [Kind.Synced]
 * @param detail only for [Kind.Failed]: the technical message, in English and never with the key
 */
data class SyncRunResult(
    val kind: Kind,
    val events: Int = 0,
    val detail: String = "",
) {
    /** Stored by name. */
    enum class Kind { Synced, SkippedDemo, SkippedNotPaired, SkippedBusy, PermissionMissing, Failed }
}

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
        // Versions before the translations stored English texts: such a record is gone until the next sync.
        val trigger = SyncTrigger.entries.find { it.name == prefs[TRIGGER] } ?: return@observe null
        val kind = SyncRunResult.Kind.entries.find { it.name == prefs[RESULT] } ?: return@observe null
        SyncRecord(
            at = Instant.fromEpochSeconds(at),
            trigger = trigger,
            result = SyncRunResult(kind, prefs[EVENTS] ?: 0, prefs[DETAIL].orEmpty()),
            ringSynced = prefs[RING_SYNCED] == true,
        )
    }

    override val lastRingSyncAt: Flow<Instant?> = store.observe(unreadable = null) { prefs ->
        prefs[RING_AT]?.let(Instant::fromEpochSeconds)
    }

    override suspend fun record(record: SyncRecord) {
        store.edit {
            it[AT] = record.at.epochSeconds
            it[TRIGGER] = record.trigger.name
            it[RESULT] = record.result.kind.name
            it[EVENTS] = record.result.events
            it[DETAIL] = record.result.detail
            it[RING_SYNCED] = record.ringSynced
            if (record.ringSynced) it[RING_AT] = record.at.epochSeconds
        }
    }

    private companion object {
        val AT = longPreferencesKey("last_at_unix")
        val TRIGGER = stringPreferencesKey("last_trigger")
        val RESULT = stringPreferencesKey("last_result")
        val EVENTS = intPreferencesKey("last_events")
        val DETAIL = stringPreferencesKey("last_detail")
        val RING_SYNCED = booleanPreferencesKey("last_ring_synced")
        val RING_AT = longPreferencesKey("last_ring_sync_unix")
    }
}
