package emirkuljanin.one.ring.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import emirkuljanin.one.ring.core.Measurements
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
 * @param measurements what [ring] measured by itself when it was last asked, or null before that
 * @param measurementsEnabledAt when this phone last switched one on, confirmed by the ring
 * @param enableAttemptAt when this phone last tried to, whatever came of it (tier 2: every run is recorded)
 */
@OptIn(ExperimentalTime::class)
data class RingSettings(
    val ring: PairedRing? = null,
    val demoOverride: Boolean? = null,
    val keyNeedsBackup: Boolean = false,
    val measurements: Measurements? = null,
    val measurementsEnabledAt: Instant? = null,
    val enableAttemptAt: Instant? = null,
) {
    /** The switch decides, or else [byDefault] until a ring is paired. */
    fun usesDemoData(byDefault: Boolean): Boolean = demoOverride ?: (byDefault && ring == null)
}

/**
 * Who we're paired with, and the "Demo data" override (secrets-and-privacy skill → Storage).
 * It holds nothing secret: the key lives only in `KeyVault`.
 */
@OptIn(ExperimentalTime::class)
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

    /**
     * Saved right after `KeyVault.store`, before `pair` (store-first, ring-safety skill). One write for both.
     * Forgets what the ring measured: a reset switches that off.
     */
    suspend fun save(ring: PairedRing, keyNeedsBackup: Boolean)

    /** The user saved the key elsewhere: ends [RingSettings.keyNeedsBackup]. */
    suspend fun confirmKeyBackup()

    suspend fun setDemoOverride(on: Boolean?)

    /** Saved right before the ring with this [serial] is told to measure. Ignored when another one is linked by now. */
    suspend fun saveEnableAttempt(serial: String, at: Instant)

    /**
     * What the ring with this [serial] says it measures. Ignored when another ring is linked by now.
     * @param enabledAt when this phone has just switched one on, or null when it changed nothing
     */
    suspend fun saveMeasurements(serial: String, measurements: Measurements, enabledAt: Instant? = null)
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
                it.remove(HEART_RATE_ON)
                it.remove(SPO2_ON)
                it.remove(ENABLED_AT)
                it.remove(ATTEMPT_AT)
            }
        }
    }

    override suspend fun confirmKeyBackup() {
        settingsAccess { store.edit { it.remove(NEEDS_BACKUP) } }
    }

    override suspend fun setDemoOverride(on: Boolean?) {
        settingsAccess { store.edit { if (on == null) it.remove(DEMO) else it[DEMO] = on } }
    }

    override suspend fun saveEnableAttempt(serial: String, at: Instant) {
        settingsAccess { store.edit { if (it[SERIAL] == serial) it[ATTEMPT_AT] = at.epochSeconds } }
    }

    override suspend fun saveMeasurements(serial: String, measurements: Measurements, enabledAt: Instant?) {
        settingsAccess {
            store.edit {
                if (it[SERIAL] != serial) return@edit
                it[HEART_RATE_ON] = measurements.heartRateOn
                it[SPO2_ON] = measurements.spo2On
                if (enabledAt != null) it[ENABLED_AT] = enabledAt.epochSeconds
            }
        }
    }

    private fun toSettings(prefs: Preferences) = RingSettings(
        ring = toRing(prefs),
        demoOverride = prefs[DEMO],
        keyNeedsBackup = prefs[NEEDS_BACKUP] == true,
        measurements = toMeasurements(prefs),
        measurementsEnabledAt = prefs[ENABLED_AT]?.let(Instant::fromEpochSeconds),
        enableAttemptAt = prefs[ATTEMPT_AT]?.let(Instant::fromEpochSeconds),
    )

    private fun toMeasurements(prefs: Preferences): Measurements? {
        val heartRateOn = prefs[HEART_RATE_ON] ?: return null
        return Measurements(heartRateOn, spo2On = prefs[SPO2_ON] ?: return null)
    }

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
        val HEART_RATE_ON = booleanPreferencesKey("heart_rate_on")
        val SPO2_ON = booleanPreferencesKey("spo2_on")
        val ENABLED_AT = longPreferencesKey("measurements_enabled_at_unix")
        val ATTEMPT_AT = longPreferencesKey("enable_attempt_at_unix")
    }
}
