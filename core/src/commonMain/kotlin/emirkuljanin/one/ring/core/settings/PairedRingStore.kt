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
 * The last time this phone told the ring to measure or to stop (tier 2: every run is recorded before it's sent).
 * @param confirmed the ring said that this run switched at least one measurement. False is not a "no": the link may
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
 */
@OptIn(ExperimentalTime::class)
data class RingSettings(
    val ring: PairedRing? = null,
    val demoOverride: Boolean? = null,
    val keyNeedsBackup: Boolean = false,
    val measurements: Measurements? = null,
    val measurementsAsked: Boolean = false,
    val lastSwitch: MeasurementSwitch? = null,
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
     * Forgets what the ring measured: a reset switches that off. [RingSettings.lastSwitch] stays for the same ring,
     * because it is a record of what this phone sent.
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
                if (it[SERIAL] != ring.serial) {
                    it.remove(SWITCH_ON)
                    it.remove(SWITCH_AT)
                    it.remove(SWITCH_CONFIRMED)
                }
                it[SERIAL] = ring.serial
                it[PERIPHERAL_ID] = ring.peripheralId
                it[PAIRED_AT] = ring.pairedAt.epochSeconds
                it[NEEDS_BACKUP] = keyNeedsBackup
                MEASURED.forEach { key -> it.remove(key) }
            }
        }
    }

    override suspend fun confirmKeyBackup() {
        settingsAccess { store.edit { it.remove(NEEDS_BACKUP) } }
    }

    override suspend fun setDemoOverride(on: Boolean?) {
        settingsAccess { store.edit { if (on == null) it.remove(DEMO) else it[DEMO] = on } }
    }

    override suspend fun saveSwitchAttempt(serial: String, on: Boolean, at: Instant): Boolean {
        var isSaved = false
        settingsAccess {
            store.edit {
                if (it[SERIAL] != serial) return@edit
                isSaved = true
                it[SWITCH_ON] = on
                it[SWITCH_AT] = at.epochSeconds
                it.remove(SWITCH_CONFIRMED)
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
                if (confirmsSwitch) it[SWITCH_CONFIRMED] = true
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
        lastSwitch = toSwitch(prefs),
    )

    private fun toSwitch(prefs: Preferences): MeasurementSwitch? {
        val on = prefs[SWITCH_ON] ?: return null
        val at = Instant.fromEpochSeconds(prefs[SWITCH_AT] ?: return null)
        return MeasurementSwitch(on, at, confirmed = prefs[SWITCH_CONFIRMED] == true)
    }

    private fun toMeasurements(prefs: Preferences): Measurements? {
        val heartRateOn = prefs[HEART_RATE_ON] ?: return null
        val spo2On = prefs[SPO2_ON] ?: return null
        return Measurements(heartRateOn, spo2On, heartRateLeftLive = prefs[HEART_RATE_LEFT_LIVE] == true)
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
        val SWITCH_ON = booleanPreferencesKey("measurement_switch_on")
        val SWITCH_AT = longPreferencesKey("measurement_switch_at_unix")
        val SWITCH_CONFIRMED = booleanPreferencesKey("measurement_switch_confirmed")
    }
}
