package emirkuljanin.one.ring.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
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
 * One sync run, kept across restarts for Device → Diagnostics (docs/product.md →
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

    /** It tried and didn't get there. A skipped run had nothing to do. */
    val isFailure: Boolean get() = kind == Kind.Failed || kind == Kind.PermissionMissing
}

interface SyncStatusStore {
    val last: Flow<SyncRecord?>

    /** The last run that nobody asked for. Opening the app often syncs, which replaces [last]. */
    val lastBackground: Flow<SyncRecord?>

    /** The last background run that failed. It stays when a later one works, often a retry minutes later. */
    val lastFailedBackground: Flow<SyncRecord?>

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
    override val last: Flow<SyncRecord?> = store.observe(unreadable = null, LAST::read)

    override val lastBackground: Flow<SyncRecord?> = store.observe(unreadable = null) { it.lastBackground() }

    override val lastFailedBackground: Flow<SyncRecord?> = store.observe(unreadable = null, FAILED_BACKGROUND::read)

    override val lastRingSyncAt: Flow<Instant?> = store.observe(unreadable = null) { prefs ->
        prefs[RING_AT]?.let(Instant::fromEpochSeconds)
    }

    override suspend fun record(record: SyncRecord) {
        store.edit {
            it.lastBackground()?.let { run -> BACKGROUND.write(it, run) } // before LAST is replaced
            LAST.write(it, record)
            if (record.trigger == SyncTrigger.Background) {
                BACKGROUND.write(it, record)
                if (record.result.isFailure) FAILED_BACKGROUND.write(it, record)
            }
            if (record.ringSynced) it[RING_AT] = record.at.epochSeconds
        }
    }

    /** Versions that kept only the last run may have left a background one there. */
    private fun Preferences.lastBackground(): SyncRecord? =
        BACKGROUND.read(this) ?: LAST.read(this)?.takeIf { it.trigger == SyncTrigger.Background }

    /** Where one [SyncRecord] is kept: a set of keys that start with [prefix]. */
    private class Slot(prefix: String) {
        private val at = longPreferencesKey("${prefix}_at_unix")
        private val trigger = stringPreferencesKey("${prefix}_trigger")
        private val result = stringPreferencesKey("${prefix}_result")
        private val events = intPreferencesKey("${prefix}_events")
        private val detail = stringPreferencesKey("${prefix}_detail")
        private val ringSynced = booleanPreferencesKey("${prefix}_ring_synced")

        fun read(prefs: Preferences): SyncRecord? {
            val at = prefs[at] ?: return null
            // Versions before the translations stored English texts: such a record is gone until the next sync.
            val trigger = SyncTrigger.entries.find { it.name == prefs[trigger] } ?: return null
            val kind = SyncRunResult.Kind.entries.find { it.name == prefs[result] } ?: return null
            return SyncRecord(
                at = Instant.fromEpochSeconds(at),
                trigger = trigger,
                result = SyncRunResult(kind, prefs[events] ?: 0, prefs[detail].orEmpty()),
                ringSynced = prefs[ringSynced] == true,
            )
        }

        fun write(prefs: MutablePreferences, record: SyncRecord) {
            prefs[at] = record.at.epochSeconds
            prefs[trigger] = record.trigger.name
            prefs[result] = record.result.kind.name
            prefs[events] = record.result.events
            prefs[detail] = record.result.detail
            prefs[ringSynced] = record.ringSynced
        }
    }

    private companion object {
        val LAST = Slot("last")
        val BACKGROUND = Slot("background")
        val FAILED_BACKGROUND = Slot("failed_background")
        val RING_AT = longPreferencesKey("last_ring_sync_unix")
    }
}
