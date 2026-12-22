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
 * What [PairedRingStore] holds, read in one go: the parts always come from the same moment. Decide from one of
 * these, never from two reads, because the second one can fail or recover on its own.
 *
 * @param ring the paired ring, or null before pairing
 * @param demoOverride the Device screen's "Demo data" switch, or null when the user hasn't touched it
 * @param keyNeedsBackup true from just before a key is installed until the user says it's saved elsewhere.
 *   Stored, so neither a failed pairing nor a restart can lose the reminder.
 */
data class RingSettings(
    val ring: PairedRing? = null,
    val demoOverride: Boolean? = null,
    val keyNeedsBackup: Boolean = false,
) {
    /** The switch decides, or else [byDefault] until a ring is paired. */
    fun usesDemoData(byDefault: Boolean): Boolean = demoOverride ?: (byDefault && ring == null)
}

/**
 * Who we're paired with, and the "Demo data" override (secrets-and-privacy skill → Storage).
 * It holds nothing secret: the key lives only in `KeyVault`.
 */
interface PairedRingStore {
    /**
     * For what the app keeps showing. Never fails: settings that can't be read look like "no ring, demo data
     * off" until they can, because made-up nights must never stand in for real ones.
     */
    val settings: Flow<RingSettings>

    /**
     * One read, for whoever acts on the answer: "not paired" and "couldn't tell" are different here, so this
     * throws a `RingError` when the settings can't be read. The other suspend functions do too.
     */
    suspend fun read(): RingSettings = settings.first()

    /** Saved right after `KeyVault.store`, before `pair` (store-first, ring-safety skill). One write for both. */
    suspend fun save(ring: PairedRing, keyNeedsBackup: Boolean)

    /** The user saved the key elsewhere: ends [RingSettings.keyNeedsBackup]. */
    suspend fun confirmKeyBackup()

    suspend fun setDemoOverride(on: Boolean?)
}

/** [PairedRingStore] in a DataStore Preferences file. */
@OptIn(ExperimentalTime::class)
internal class DataStorePairedRingStore(private val store: DataStore<Preferences>) : PairedRingStore {
    override val settings: Flow<RingSettings> =
        store.observe(unreadable = RingSettings(demoOverride = false), ::toSettings)

    override suspend fun read(): RingSettings = settingsAccess { toSettings(store.data.first()) }

    override suspend fun save(ring: PairedRing, keyNeedsBackup: Boolean) {
        settingsAccess {
            store.edit {
                it[SERIAL] = ring.serial
                it[PERIPHERAL_ID] = ring.peripheralId
                it[PAIRED_AT] = ring.pairedAt.epochSeconds
                it[NEEDS_BACKUP] = keyNeedsBackup
            }
        }
    }

    override suspend fun confirmKeyBackup() {
        settingsAccess { store.edit { it.remove(NEEDS_BACKUP) } }
    }

    override suspend fun setDemoOverride(on: Boolean?) {
        settingsAccess { store.edit { if (on == null) it.remove(DEMO) else it[DEMO] = on } }
    }

    private fun toSettings(prefs: Preferences) =
        RingSettings(toRing(prefs), prefs[DEMO], keyNeedsBackup = prefs[NEEDS_BACKUP] == true)

    private fun toRing(prefs: Preferences): PairedRing? {
        val serial = prefs[SERIAL] ?: return null
        return PairedRing(
            serial = serial,
            peripheralId = prefs[PERIPHERAL_ID].orEmpty(),
            pairedAt = Instant.fromEpochSeconds(prefs[PAIRED_AT] ?: 0),
        )
    }

    private companion object {
        val SERIAL = stringPreferencesKey("serial")
        val PERIPHERAL_ID = stringPreferencesKey("peripheral_id")
        val PAIRED_AT = longPreferencesKey("paired_at_unix")
        val DEMO = booleanPreferencesKey("demo_override")
        val NEEDS_BACKUP = booleanPreferencesKey("key_needs_backup")
    }
}
