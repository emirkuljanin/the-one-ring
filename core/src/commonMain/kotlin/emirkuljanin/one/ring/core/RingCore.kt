package emirkuljanin.one.ring.core

import emirkuljanin.one.ring.core.ble.ConnectedRing
import emirkuljanin.one.ring.core.domain.model.Person

/**
 * The app's only door into the Rust core. Everything above `:core` (repositories,
 * ViewModels, UI) depends on this interface, never on the generated bindings.
 *
 * Why an interface: tests use a fake, so they don't need the native library; demo mode
 * swaps in synthetic data; and if we ever replace Gobley (docs/adr/0002, "Plan B"), only the
 * implementation changes.
 *
 * Every member is `suspend`: the implementation moves blocking FFI calls off the
 * main thread. Session members throw [RingError] (never a binding type).
 */
@Suppress("TooManyFunctions") // one per core call
interface RingCore {
    /** Version string of the Rust bridge, e.g. "ring-bridge 0.1.0". */
    suspend fun coreVersion(): String

    /**
     * The dashboard summary JSON for the database at [dbPath] (docs/data-model.md).
     * [tzOffsetHours] is hours from UTC and may be fractional. [person] is who the calories are for: null
     * means upstream's default person. It never throws: failures come back as `{"error": "…"}`, and the
     * repository maps them.
     */
    suspend fun summaryJson(dbPath: String, tzOffsetHours: Double, person: Person?): String

    /**
     * Heart rate per hour of the local clock (docs/data-model.md → Other queries), for the last [days] days
     * before the newest reading. It never throws: failures come back as `{"error": "…"}`.
     */
    suspend fun hourlyHrJson(dbPath: String, tzOffsetHours: Double, days: Int): String

    /**
     * How often the ring sent each value of its asleep signal (docs/data-model.md → Other queries), for Diagnostics.
     * It never throws: failures come back as `{"error": "…"}`.
     */
    suspend fun asleepSignalJson(dbPath: String): String

    /**
     * Device and data-health JSON for the Device screen and "last sync" (docs/data-model.md).
     * It never throws: failures come back as `{"error": "…"}`.
     */
    suspend fun quickSummaryJson(dbPath: String): String

    /**
     * Writes a clean single-file copy of the database at [dbPath] to [destPath], replacing what's there. Returns its
     * size in bytes. The auth key is never in the database. Reads only: a running sync can go on.
     */
    suspend fun backupDatabase(dbPath: String, destPath: String): Long

    /** A fresh auth key from the system CSPRNG. Store it in `KeyVault` before pairing. */
    suspend fun mintKeyHex(): String

    /** Whether [hex] is a well-formed auth key (32 hex chars), for the key import screen. */
    suspend fun isValidKeyHex(hex: String): Boolean

    /** The ring's serial over [ring]. **Tier 0**: no auth, changes nothing on the ring. */
    suspend fun readSerial(ring: ConnectedRing): String

    /**
     * Installs [existingKeyHex] on a **factory-reset** ring and verifies it. Always pass the key
     * that was already stored in `KeyVault` (store-first, ring-safety skill). Hard stop: the first
     * real pairing needs the owner (ADR 0004).
     */
    suspend fun pair(ring: ConnectedRing, existingKeyHex: String): PairResult

    /**
     * Authenticates and drains the ring's history into the database at [dbPath] (tier 1).
     * Resumable: after a dropped link, reconnect and call again.
     */
    suspend fun sync(
        ring: ConnectedRing,
        dbPath: String,
        keyHex: String,
        onProgress: (SyncProgress) -> Unit,
    ): SyncResult

    /**
     * Switches daytime heart rate and SpO2 [on] or off and returns what the ring says afterwards. Changes only what
     * isn't like that yet.
     * **Tier 2**: only `MeasurementSwitcher` calls it, after the user confirmed. Running it on the real ring is a
     * hard stop: ask the owner each time (ring-safety skill).
     */
    suspend fun setMeasurements(ring: ConnectedRing, keyHex: String, on: Boolean): SwitchReport

    /**
     * Switches the ring's step data [on] or off and returns what the ring says afterwards. It records how the finger
     * moves and never counts steps itself. Daytime heart rate and SpO2 stay as they are.
     * **Tier 2**: only `StepDataSwitcher` calls it, after the user confirmed. Running it on the real ring is a hard
     * stop: ask the owner each time (ring-safety skill).
     */
    suspend fun setStepData(ring: ConnectedRing, keyHex: String, on: Boolean): StepDataReport

    /**
     * Measures the pulse beat by beat, for up to 60 seconds or until [untilStopped] returns. Then it puts the ring's
     * daytime heart rate mode back as it was, and checks that. [onSignal] is called from a background thread.
     * End it with [untilStopped]: cancelling breaks off at once and puts nothing back.
     * **Tier 2**: only `LiveHeartRateMeter` calls it, after the user confirmed. Running it on the real ring is a
     * hard stop: ask the owner (ring-safety skill).
     */
    suspend fun measureLive(
        ring: ConnectedRing,
        keyHex: String,
        untilStopped: suspend () -> Unit,
        onSignal: (LiveSignal) -> Unit,
    ): LiveReport
}
