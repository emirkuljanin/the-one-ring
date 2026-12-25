package emirkuljanin.one.ring.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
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
 * The last time this phone switched the ring's measurements, or its step data (tier 2: every run is recorded before
 * it's sent).
 * @param confirmed the ring said that this run switched something. False is not a "no": the link may
 *   have dropped before the answer.
 */
@OptIn(ExperimentalTime::class)
data class MeasurementSwitch(
    val on: Boolean,
    val at: Instant,
    val confirmed: Boolean = false,
)

/**
 * What [PairedRingStore] holds, read in one go: the parts always come from the same moment. Decide from one of
 * these, never from two reads, because the second one can fail or recover on its own.
 *
 * @param ring the paired ring, or null before pairing
 * @param demoOverride the Device screen's "Demo data" switch, or null when the user hasn't touched it
 * @param keyNeedsBackup true from just before a key is installed until the user says it's saved elsewhere.
 *   Stored, so neither a failed pairing nor a restart can lose the reminder.
 * @param measurements what [ring] last said it measures by itself, or null before its first answer
 * @param measurementsAsked a sync has asked for [measurements], whether the ring answered or not
 * @param stepDataOn whether [ring] last said it records step data, or null before its first answer
 * @param stepDataAsked the same as [measurementsAsked], for [stepDataOn]
 */
@OptIn(ExperimentalTime::class)
data class RingSettings(
    val ring: PairedRing? = null,
    val demoOverride: Boolean? = null,
    val keyNeedsBackup: Boolean = false,
    val measurements: Measurements? = null,
    val measurementsAsked: Boolean = false,
    val lastSwitch: MeasurementSwitch? = null,
    val stepDataOn: Boolean? = null,
    val stepDataAsked: Boolean = false,
    val lastStepDataSwitch: MeasurementSwitch? = null,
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
     * Forgets what the ring measured and recorded: a reset may switch that off. [RingSettings.lastSwitch] and
     * [RingSettings.lastStepDataSwitch] stay for the same ring, because they record what this phone sent.
     */
    suspend fun save(ring: PairedRing, keyNeedsBackup: Boolean)

    /** The user saved the key elsewhere: ends [RingSettings.keyNeedsBackup]. */
    suspend fun confirmKeyBackup()

    suspend fun setDemoOverride(on: Boolean?)

    /**
     * [RingSettings.lastSwitch], saved right before the ring with this [serial] is told.
     * @return false when nothing was saved, because another ring is linked by now. Then nothing may be sent either.
     */
    suspend fun saveSwitchAttempt(serial: String, on: Boolean, at: Instant): Boolean

    /**
     * What the ring with this [serial] says it measures. Ignored when another ring is linked by now.
     * @param measurements null when it was asked and didn't say: an earlier answer stays
     * @param confirmsSwitch this answer shows that the attempt saved before it switched something
     */
    suspend fun saveMeasurements(serial: String, measurements: Measurements?, confirmsSwitch: Boolean = false)

    /** What the ring with this [serial] said may not be true any more: unknown until it's asked again. */
    suspend fun forgetMeasurements(serial: String)

    /** The same as [saveSwitchAttempt], for [RingSettings.lastStepDataSwitch]. */
    suspend fun saveStepDataAttempt(serial: String, on: Boolean, at: Instant): Boolean

    /** The same as [saveMeasurements], for [RingSettings.stepDataOn]. */
    suspend fun saveStepData(serial: String, on: Boolean?, confirmsSwitch: Boolean = false)
}

/** [PairedRingStore] in a DataStore Preferences file. */
@OptIn(ExperimentalTime::class)
@Suppress("TooManyFunctions") // one per setting, and all of them live in one file
internal class DataStorePairedRingStore(private val store: DataStore<Preferences>) : PairedRingStore {
    override val settings: Flow<RingSettings> =
        store.observe(unreadable = RingSettings(demoOverride = false), ::toSettings)

    override suspend fun read(): RingSettings = settingsAccess { toSettings(store.data.first()) }

    override suspend fun save(ring: PairedRing, keyNeedsBackup: Boolean) {
        settingsAccess {
            store.edit {
                if (it[SERIAL] != ring.serial) {
                    MEASUREMENT_SWITCH.clear(it)
                    STEP_DATA_SWITCH.clear(it)
                }
                it[SERIAL] = ring.serial
                it[PERIPHERAL_ID] = ring.peripheralId
                it[PAIRED_AT] = ring.pairedAt.epochSeconds
                it[NEEDS_BACKUP] = keyNeedsBackup
                (MEASURED + RECORDED).forEach { key -> it.remove(key) }
            }
        }
    }

    override suspend fun confirmKeyBackup() {
        settingsAccess { store.edit { it.remove(NEEDS_BACKUP) } }
    }

    override suspend fun setDemoOverride(on: Boolean?) {
        settingsAccess { store.edit { if (on == null) it.remove(DEMO) else it[DEMO] = on } }
    }

    override suspend fun saveSwitchAttempt(serial: String, on: Boolean, at: Instant): Boolean =
        saveAttempt(MEASUREMENT_SWITCH, serial, on, at)

    override suspend fun saveStepDataAttempt(serial: String, on: Boolean, at: Instant): Boolean =
        saveAttempt(STEP_DATA_SWITCH, serial, on, at)

    private suspend fun saveAttempt(keys: SwitchKeys, serial: String, on: Boolean, at: Instant): Boolean {
        var isSaved = false
        settingsAccess {
            store.edit {
                if (it[SERIAL] != serial) return@edit
                isSaved = true
                it[keys.on] = on
                it[keys.at] = at.epochSeconds
                it.remove(keys.confirmed)
            }
        }
        return isSaved
    }

    override suspend fun saveMeasurements(serial: String, measurements: Measurements?, confirmsSwitch: Boolean) {
        settingsAccess {
            store.edit {
                if (it[SERIAL] != serial) return@edit
                it[ASKED] = true
                if (measurements != null) {
                    it[HEART_RATE_ON] = measurements.heartRateOn
                    it[SPO2_ON] = measurements.spo2On
                    it[HEART_RATE_LEFT_LIVE] = measurements.heartRateLeftLive
                }
                if (confirmsSwitch) it[MEASUREMENT_SWITCH.confirmed] = true
            }
        }
    }

    override suspend fun saveStepData(serial: String, on: Boolean?, confirmsSwitch: Boolean) {
        settingsAccess {
            store.edit {
                if (it[SERIAL] != serial) return@edit
                it[STEP_DATA_ASKED] = true
                if (on != null) it[STEP_DATA_ON] = on
                if (confirmsSwitch) it[STEP_DATA_SWITCH.confirmed] = true
            }
        }
    }

    override suspend fun forgetMeasurements(serial: String) {
        settingsAccess {
            store.edit { if (it[SERIAL] == serial) MEASURED.forEach { key -> it.remove(key) } }
        }
    }

    private fun toSettings(prefs: Preferences) = RingSettings(
        ring = prefs[SERIAL]?.let { serial ->
            PairedRing(
                serial = serial,
                peripheralId = prefs[PERIPHERAL_ID].orEmpty(),
                pairedAt = Instant.fromEpochSeconds(prefs[PAIRED_AT] ?: 0),
            )
        },
        demoOverride = prefs[DEMO],
        keyNeedsBackup = prefs[NEEDS_BACKUP] == true,
        measurements = toMeasurements(prefs),
        measurementsAsked = prefs[ASKED] == true,
        lastSwitch = MEASUREMENT_SWITCH.read(prefs),
        stepDataOn = prefs[STEP_DATA_ON],
        stepDataAsked = prefs[STEP_DATA_ASKED] == true,
        lastStepDataSwitch = STEP_DATA_SWITCH.read(prefs),
    )

    private fun toMeasurements(prefs: Preferences): Measurements? {
        val heartRateOn = prefs[HEART_RATE_ON] ?: return null
        val spo2On = prefs[SPO2_ON] ?: return null
        return Measurements(heartRateOn, spo2On, heartRateLeftLive = prefs[HEART_RATE_LEFT_LIVE] == true)
    }

    /** Where one kind of [MeasurementSwitch] is kept. */
    private class SwitchKeys(name: String) {
        val on = booleanPreferencesKey("${name}_on")
        val at = longPreferencesKey("${name}_at_unix")
        val confirmed = booleanPreferencesKey("${name}_confirmed")

        fun read(prefs: Preferences): MeasurementSwitch? {
            val on = prefs[on] ?: return null
            val at = Instant.fromEpochSeconds(prefs[at] ?: return null)
            return MeasurementSwitch(on, at, confirmed = prefs[confirmed] == true)
        }

        fun clear(prefs: MutablePreferences) {
            prefs.remove(on)
            prefs.remove(at)
            prefs.remove(confirmed)
        }
    }

    private companion object {
        val SERIAL = stringPreferencesKey("serial")
        val PERIPHERAL_ID = stringPreferencesKey("peripheral_id")
        val PAIRED_AT = longPreferencesKey("paired_at_unix")
        val DEMO = booleanPreferencesKey("demo_override")
        val NEEDS_BACKUP = booleanPreferencesKey("key_needs_backup")
        val HEART_RATE_ON = booleanPreferencesKey("heart_rate_on")
        val SPO2_ON = booleanPreferencesKey("spo2_on")
        val HEART_RATE_LEFT_LIVE = booleanPreferencesKey("heart_rate_left_live")
        val ASKED = booleanPreferencesKey("measurements_asked")
        val MEASURED = listOf(HEART_RATE_ON, SPO2_ON, HEART_RATE_LEFT_LIVE, ASKED)
        val MEASUREMENT_SWITCH = SwitchKeys("measurement_switch")
        val STEP_DATA_ON = booleanPreferencesKey("step_data_on")
        val STEP_DATA_ASKED = booleanPreferencesKey("step_data_asked")
        val RECORDED = listOf(STEP_DATA_ON, STEP_DATA_ASKED)
        val STEP_DATA_SWITCH = SwitchKeys("step_data_switch")
    }
}
