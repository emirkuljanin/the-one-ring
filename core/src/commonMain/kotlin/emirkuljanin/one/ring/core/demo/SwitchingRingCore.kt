package emirkuljanin.one.ring.core.demo

import emirkuljanin.one.ring.core.LiveReport
import emirkuljanin.one.ring.core.LiveSignal
import emirkuljanin.one.ring.core.PairResult
import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.StepDataReport
import emirkuljanin.one.ring.core.SwitchReport
import emirkuljanin.one.ring.core.SyncProgress
import emirkuljanin.one.ring.core.SyncResult
import emirkuljanin.one.ring.core.ble.ConnectedRing
import emirkuljanin.one.ring.core.domain.model.Person

/**
 * Picks the [real] or the [demo] core on every call, so the Device screen's "Demo data" switch works
 * without a restart (docs/product.md → Demo mode).
 */
@Suppress("TooManyFunctions") // One function per RingCore member, plus the choice.
class SwitchingRingCore(
    private val real: RingCore,
    private val demo: RingCore,
    private val isDemo: suspend () -> Boolean,
) : RingCore {
    private suspend fun current(): RingCore = if (isDemo()) demo else real

    override suspend fun coreVersion(): String = current().coreVersion()

    override suspend fun summaryJson(dbPath: String, tzOffsetHours: Double, person: Person?): String =
        current().summaryJson(dbPath, tzOffsetHours, person)

    override suspend fun hourlyHrJson(dbPath: String, tzOffsetHours: Double, days: Int): String =
        current().hourlyHrJson(dbPath, tzOffsetHours, days)

    override suspend fun asleepSignalJson(dbPath: String): String = current().asleepSignalJson(dbPath)

    override suspend fun quickSummaryJson(dbPath: String): String = current().quickSummaryJson(dbPath)

    override suspend fun backupDatabase(dbPath: String, destPath: String): Long =
        current().backupDatabase(dbPath, destPath)

    override suspend fun mintKeyHex(): String = current().mintKeyHex()

    override suspend fun isValidKeyHex(hex: String): Boolean = current().isValidKeyHex(hex)

    override suspend fun readSerial(ring: ConnectedRing): String = current().readSerial(ring)

    override suspend fun pair(ring: ConnectedRing, existingKeyHex: String): PairResult =
        current().pair(ring, existingKeyHex)

    override suspend fun sync(
        ring: ConnectedRing,
        dbPath: String,
        keyHex: String,
        onProgress: (SyncProgress) -> Unit,
    ): SyncResult = current().sync(ring, dbPath, keyHex, onProgress)

    override suspend fun setMeasurements(ring: ConnectedRing, keyHex: String, on: Boolean): SwitchReport =
        current().setMeasurements(ring, keyHex, on)

    override suspend fun setStepData(ring: ConnectedRing, keyHex: String, on: Boolean): StepDataReport =
        current().setStepData(ring, keyHex, on)

    override suspend fun measureLive(
        ring: ConnectedRing,
        keyHex: String,
        untilStopped: suspend () -> Unit,
        onSignal: (LiveSignal) -> Unit,
    ): LiveReport = current().measureLive(ring, keyHex, untilStopped, onSignal)
}
