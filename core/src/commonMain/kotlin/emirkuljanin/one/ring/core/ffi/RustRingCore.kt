package emirkuljanin.one.ring.core.ffi

import emirkuljanin.one.ring.core.Measurements
import emirkuljanin.one.ring.core.PairResult
import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.SwitchReport
import emirkuljanin.one.ring.core.SyncProgress
import emirkuljanin.one.ring.core.SyncResult
import emirkuljanin.one.ring.core.ble.ConnectedRing
import emirkuljanin.one.ring.core.domain.model.Person
import emirkuljanin.one.ring.core.domain.model.Sex
import emirkuljanin.one.ring.core.ffi.bindings.InternalException
import emirkuljanin.one.ring.core.ffi.bindings.SyncException
import emirkuljanin.one.ring.core.ffi.bindings.SyncProgressListener
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import emirkuljanin.one.ring.core.ffi.bindings.Measurements as FfiMeasurements
import emirkuljanin.one.ring.core.ffi.bindings.Person as FfiPerson
import emirkuljanin.one.ring.core.ffi.bindings.Sex as FfiSex
import emirkuljanin.one.ring.core.ffi.bindings.backupDatabase as ffiBackupDatabase
import emirkuljanin.one.ring.core.ffi.bindings.coreVersion as ffiCoreVersion
import emirkuljanin.one.ring.core.ffi.bindings.hourlyHrJson as ffiHourlyHrJson
import emirkuljanin.one.ring.core.ffi.bindings.isValidKeyHex as ffiIsValidKeyHex
import emirkuljanin.one.ring.core.ffi.bindings.mintKeyHex as ffiMintKeyHex
import emirkuljanin.one.ring.core.ffi.bindings.quickSummaryJson as ffiQuickSummaryJson
import emirkuljanin.one.ring.core.ffi.bindings.summaryJson as ffiSummaryJson

/**
 * [RingCore] backed by the Rust `ring-bridge` crate through Gobley-generated bindings.
 *
 * This is common code: Gobley generates the bindings for every target (JNA on
 * Android, cinterop on iOS), so one implementation serves both platforms. Only this
 * package may import `...ffi.bindings`. Map binding types to our own types here.
 */
@Suppress("TooManyFunctions") // One function per RingCore member, and nothing else.
class RustRingCore(private val dispatcher: CoroutineDispatcher = Dispatchers.Default) : RingCore {
    override suspend fun coreVersion(): String = call { ffiCoreVersion() }

    // The JSON queries never throw: a panic comes back as an error body, like any query failure.
    override suspend fun summaryJson(dbPath: String, tzOffsetHours: Double, person: Person?): String =
        query { ffiSummaryJson(dbPath, tzOffsetHours, person?.toBinding()) }

    override suspend fun hourlyHrJson(dbPath: String, tzOffsetHours: Double, days: Int): String =
        query { ffiHourlyHrJson(dbPath, tzOffsetHours, days.toUInt()) }

    override suspend fun quickSummaryJson(dbPath: String): String = query { ffiQuickSummaryJson(dbPath) }

    override suspend fun backupDatabase(dbPath: String, destPath: String): Long = call {
        try {
            ffiBackupDatabase(dbPath, destPath).toLong()
        } catch (e: SyncException) {
            throw e.toRingError()
        }
    }

    override suspend fun mintKeyHex(): String = call {
        try {
            ffiMintKeyHex()
        } catch (e: SyncException) {
            throw e.toRingError()
        }
    }

    override suspend fun isValidKeyHex(hex: String): Boolean = call { ffiIsValidKeyHex(hex) }

    override suspend fun readSerial(ring: ConnectedRing): String =
        withContext(dispatcher) { runRingSession(ring) { it.readSerial() } }

    override suspend fun pair(ring: ConnectedRing, existingKeyHex: String): PairResult = withContext(dispatcher) {
        runRingSession(ring) { session ->
            val report = session.pair(existingKeyHex)
            PairResult(serial = report.serial, keyHex = report.keyHex, minted = report.minted)
        }
    }

    override suspend fun sync(
        ring: ConnectedRing,
        dbPath: String,
        keyHex: String,
        onProgress: (SyncProgress) -> Unit,
    ): SyncResult = withContext(dispatcher) {
        val listener = object : SyncProgressListener {
            // Called from Rust worker threads: just hand the values over. Progress is best-effort, so
            // an exception here must never reach Rust (it would turn into a panic and fail the sync).
            @Suppress("TooGenericExceptionCaught")
            override fun onProgress(stage: String, bytesLeft: ULong, eventsSynced: UInt) {
                try {
                    onProgress(SyncProgress(stage, bytesLeft.toLong(), eventsSynced.toInt()))
                } catch (_: Exception) {
                    // Ignored on purpose: see above.
                }
            }
        }
        runRingSession(ring) { session ->
            val report = session.sync(dbPath, keyHex, listener)
            SyncResult(
                serial = report.serial,
                eventsSynced = report.eventsSynced.toInt(),
                inserted = report.inserted.toInt(),
                nextCursor = report.nextCursor.toLong(),
                measurements = report.measurements?.toCore(),
            )
        }
    }

    override suspend fun setMeasurements(ring: ConnectedRing, keyHex: String, on: Boolean): SwitchReport =
        withContext(dispatcher) {
            val report = runRingSession(ring) { it.setMeasurements(keyHex, on) }
            SwitchReport(report.measurements.toCore(), report.changed)
        }

    private fun FfiMeasurements.toCore() = Measurements(heartRateOn = heartRateOn, spo2On = spo2On)

    private fun Person.toBinding() = FfiPerson(
        sex = when (sex) {
            Sex.Female -> FfiSex.FEMALE
            Sex.Male -> FfiSex.MALE
            Sex.Unspecified -> FfiSex.UNSPECIFIED
        },
        ageYears = ageYears.toDouble(),
        weightKg = weightKg,
    )

    /** A plain FFI call off the main thread; a Rust panic becomes [RingError.Internal]. */
    private suspend fun <T> call(block: () -> T): T = withContext(dispatcher) {
        try {
            block()
        } catch (_: InternalException) {
            throw RingError.Internal()
        }
    }

    private suspend fun query(block: () -> String): String = try {
        call(block)
    } catch (_: RingError.Internal) {
        """{"error":"internal error in the ring core"}"""
    }
}
