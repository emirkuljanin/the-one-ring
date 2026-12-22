package emirkuljanin.one.ring.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import emirkuljanin.one.ring.core.security.redactId
import emirkuljanin.one.ring.core.security.redactSerial
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** The ring this phone is paired with. Not secret, but redacted when printed. */
@OptIn(ExperimentalTime::class)
data class PairedRing(
    val serial: String,
    val peripheralId: String,
    val pairedAt: Instant,
) {
    override fun toString(): String =
        "PairedRing(serial=${redactSerial(serial)}, peripheralId=${redactId(peripheralId)}, pairedAt=$pairedAt)"
}

/**
 * Who we're paired with, and the "Demo data" override (secrets-and-privacy skill → Storage).
 * It holds nothing secret: the key lives only in `KeyVault`.
 */
interface PairedRingStore {
    /** The paired ring, or null before pairing. */
    val pairedRing: Flow<PairedRing?>

    /** The Device screen's "Demo data" toggle, or null when the user hasn't touched it. */
    val demoOverride: Flow<Boolean?>

    /**
     * True from just before a key is installed until the user says it's saved elsewhere. Stored, so neither
     * a failed pairing nor a restart can lose the reminder.
     */
    val keyNeedsBackup: Flow<Boolean>

    suspend fun current(): PairedRing? = pairedRing.first()

    /** Saved right after `KeyVault.store`, before `pair` (store-first, ring-safety skill). One write for both. */
    suspend fun save(ring: PairedRing, keyNeedsBackup: Boolean)

    /** The user saved the key elsewhere: ends [keyNeedsBackup]. */
    suspend fun confirmKeyBackup()

    suspend fun setDemoOverride(on: Boolean?)
}

/** [PairedRingStore] in a DataStore Preferences file. */
@OptIn(ExperimentalTime::class)
internal class DataStorePairedRingStore(private val store: DataStore<Preferences>) : PairedRingStore {
    override val pairedRing: Flow<PairedRing?> = store.data.map { prefs ->
        val serial = prefs[SERIAL] ?: return@map null
        PairedRing(
            serial = serial,
            peripheralId = prefs[PERIPHERAL_ID].orEmpty(),
            pairedAt = Instant.fromEpochSeconds(prefs[PAIRED_AT] ?: 0),
        )
    }

    override val demoOverride: Flow<Boolean?> = store.data.map { it[DEMO] }

    override val keyNeedsBackup: Flow<Boolean> = store.data.map { it[NEEDS_BACKUP] == true }

    override suspend fun save(ring: PairedRing, keyNeedsBackup: Boolean) {
        store.edit {
            it[SERIAL] = ring.serial
            it[PERIPHERAL_ID] = ring.peripheralId
            it[PAIRED_AT] = ring.pairedAt.epochSeconds
            it[NEEDS_BACKUP] = keyNeedsBackup
        }
    }

    override suspend fun confirmKeyBackup() {
        store.edit { it.remove(NEEDS_BACKUP) }
    }

    override suspend fun setDemoOverride(on: Boolean?) {
        store.edit { if (on == null) it.remove(DEMO) else it[DEMO] = on }
    }

    private companion object {
        val SERIAL = stringPreferencesKey("serial")
        val PERIPHERAL_ID = stringPreferencesKey("peripheral_id")
        val PAIRED_AT = longPreferencesKey("paired_at_unix")
        val DEMO = booleanPreferencesKey("demo_override")
        val NEEDS_BACKUP = booleanPreferencesKey("key_needs_backup")
    }
}
