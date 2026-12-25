package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.LiveReport
import emirkuljanin.one.ring.core.LiveSignal
import emirkuljanin.one.ring.core.Measurements
import emirkuljanin.one.ring.core.PairResult
import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.StepDataReport
import emirkuljanin.one.ring.core.SwitchReport
import emirkuljanin.one.ring.core.SyncProgress
import emirkuljanin.one.ring.core.SyncResult
import emirkuljanin.one.ring.core.ble.ConnectedRing
import emirkuljanin.one.ring.core.domain.model.Person
import kotlinx.coroutines.CompletableDeferred

/**
 * Test double for [RingCore], shared by every module's tests.
 *
 * Tests run on the host JVM (and the iOS simulator in CI), so they use fakes, never
 * `RustRingCore`. The real FFI is covered by `cargo test` in rust/ and by on-device runs.
 * When you add a member to [RingCore], add it here too, with a configurable result and a
 * record of the calls.
 */
@Suppress("TooManyFunctions") // one per core call
class FakeRingCore(
    var version: String = "ring-bridge 0.0.0-fake",
    var summary: String = "{\"nights\":[]}",
    var quickSummary: String = "{\"device\":null}",
    var hourlyHr: String = "{\"hours\":[]}",
    var asleepSignal: String = "{\"values\":[]}",
    var serial: String = "FAKE00001234",
    var syncResult: SyncResult = SyncResult(serial = "FAKE00001234", eventsSynced = 12, inserted = 10, nextCursor = 12),
    /** Thrown by [sync] instead of returning [syncResult]. */
    var syncError: Exception? = null,
    /** Progress tags [sync] reports before finishing. */
    var syncStages: List<String> = listOf("auth", "setup", "time", "sync"),
) : RingCore {
    var coreVersionCalls = 0
        private set

    /** Every `summaryJson` call as (dbPath, tzOffsetHours). */
    val summaryCalls = mutableListOf<Pair<String, Double>>()

    /** Who the last `summaryJson` call was for. */
    var lastPerson: Person? = null
        private set

    /** Every `hourlyHrJson` call as (dbPath, tzOffsetHours, days). */
    val hourlyHrCalls = mutableListOf<Triple<String, Double, Int>>()

    /** Every `sync` call as (ring, dbPath). The key is recorded only as "was it non-empty". */
    val syncCalls = mutableListOf<Pair<ConnectedRing, String>>()
    var lastSyncHadKey: Boolean? = null
        private set

    /** Every `backupDatabase` call as (dbPath, destPath). */
    val backupCalls = mutableListOf<Pair<String, String>>()

    /** Called inside [backupDatabase] with the destination: write a file there, or throw. Returns the size. */
    var onBackup: suspend (String) -> Long = { 0 }

    /** Called inside [pair] before it answers, so tests can check what was stored by then, or throw. */
    var onPair: suspend () -> Unit = {}
    var pairCalls = 0
        private set
    var mintCalls = 0
        private set

    /** Every `setMeasurements` call as (ring, on). The key is recorded only as "was it non-empty". */
    val switchCalls = mutableListOf<Pair<ConnectedRing, Boolean>>()
    var lastSwitchHadKey: Boolean? = null
        private set

    /** What [setMeasurements] answers: return, wait or throw. */
    var onSwitch: suspend (Boolean) -> SwitchReport = { on ->
        SwitchReport(Measurements(heartRateOn = on, spo2On = on), changed = true)
    }

    /** Every `setStepData` call as (ring, on). The key is recorded only as "was it non-empty". */
    val stepDataCalls = mutableListOf<Pair<ConnectedRing, Boolean>>()
    var lastStepDataHadKey: Boolean? = null
        private set

    /** What [setStepData] answers: return, wait or throw. */
    var onStepData: suspend (Boolean) -> StepDataReport = { on -> StepDataReport(on, changed = true) }

    /** Every `measureLive` call's ring. The key is recorded only as "was it non-empty". */
    val liveCalls = mutableListOf<ConnectedRing>()
    var lastLiveHadKey: Boolean? = null
        private set

    /** What [measureLive] does with its `untilStopped` and `onSignal`: report, wait, return or throw. */
    var onMeasureLive: suspend (suspend () -> Unit, (LiveSignal) -> Unit) -> LiveReport = { untilStopped, onSignal ->
        onSignal(LiveSignal.Started)
        untilStopped()
        LiveReport(putBack = true)
    }

    /** When set, [sync] suspends until it's completed (to test joining a running sync). */
    var syncGate: CompletableDeferred<Unit>? = null

    override suspend fun coreVersion(): String {
        coreVersionCalls++
        return version
    }

    override suspend fun summaryJson(dbPath: String, tzOffsetHours: Double, person: Person?): String {
        summaryCalls += dbPath to tzOffsetHours
        lastPerson = person
        return summary
    }

    override suspend fun hourlyHrJson(dbPath: String, tzOffsetHours: Double, days: Int): String {
        hourlyHrCalls += Triple(dbPath, tzOffsetHours, days)
        return hourlyHr
    }

    override suspend fun asleepSignalJson(dbPath: String): String = asleepSignal

    override suspend fun quickSummaryJson(dbPath: String): String = quickSummary

    override suspend fun backupDatabase(dbPath: String, destPath: String): Long {
        backupCalls += dbPath to destPath
        return onBackup(destPath)
    }

    override suspend fun mintKeyHex(): String {
        mintCalls++
        return SYNTHETIC_KEY
    }

    override suspend fun isValidKeyHex(hex: String): Boolean = hex.length == KEY_HEX_CHARS && hex.all { it in HEX }

    override suspend fun readSerial(ring: ConnectedRing): String = serial

    override suspend fun pair(ring: ConnectedRing, existingKeyHex: String): PairResult {
        pairCalls++
        onPair()
        return PairResult(serial = serial, keyHex = existingKeyHex, minted = false)
    }

    override suspend fun sync(
        ring: ConnectedRing,
        dbPath: String,
        keyHex: String,
        onProgress: (SyncProgress) -> Unit,
    ): SyncResult {
        syncCalls += ring to dbPath
        lastSyncHadKey = keyHex.isNotEmpty()
        syncStages.forEach { onProgress(SyncProgress(it, bytesLeft = 0, eventsSynced = syncResult.eventsSynced)) }
        syncGate?.await()
        syncError?.let { throw it }
        return syncResult
    }

    override suspend fun setMeasurements(ring: ConnectedRing, keyHex: String, on: Boolean): SwitchReport {
        switchCalls += ring to on
        lastSwitchHadKey = keyHex.isNotEmpty()
        return onSwitch(on)
    }

    override suspend fun setStepData(ring: ConnectedRing, keyHex: String, on: Boolean): StepDataReport {
        stepDataCalls += ring to on
        lastStepDataHadKey = keyHex.isNotEmpty()
        return onStepData(on)
    }

    override suspend fun measureLive(
        ring: ConnectedRing,
        keyHex: String,
        untilStopped: suspend () -> Unit,
        onSignal: (LiveSignal) -> Unit,
    ): LiveReport {
        liveCalls += ring
        lastLiveHadKey = keyHex.isNotEmpty()
        return onMeasureLive(untilStopped, onSignal)
    }

    companion object {
        /** The only key value tests use (allowed by the architecture rule on synthetic keys). */
        const val SYNTHETIC_KEY = "0123456789abcdef0123456789abcdef"
        private const val KEY_HEX_CHARS = 32
        private const val HEX = "0123456789abcdefABCDEF"
    }
}
