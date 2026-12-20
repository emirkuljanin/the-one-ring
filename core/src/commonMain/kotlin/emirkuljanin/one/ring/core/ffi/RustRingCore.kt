package emirkuljanin.one.ring.core.ffi

import emirkuljanin.one.ring.core.PairResult
import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.SyncProgress
import emirkuljanin.one.ring.core.SyncResult
import emirkuljanin.one.ring.core.ble.ConnectedRing
import emirkuljanin.one.ring.core.ffi.bindings.InternalException
import emirkuljanin.one.ring.core.ffi.bindings.SyncException
import emirkuljanin.one.ring.core.ffi.bindings.SyncProgressListener
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import emirkuljanin.one.ring.core.ffi.bindings.coreVersion as ffiCoreVersion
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
class RustRingCore(private val dispatcher: CoroutineDispatcher = Dispatchers.Default) : RingCore {
    override suspend fun coreVersion(): String = withContext(dispatcher) { ffiCoreVersion() }

    override suspend fun summaryJson(dbPath: String, tzOffsetHours: Double): String =
        withContext(dispatcher) { ffiSummaryJson(dbPath, tzOffsetHours) }

    override suspend fun quickSummaryJson(dbPath: String): String =
        withContext(dispatcher) { ffiQuickSummaryJson(dbPath) }

    override suspend fun mintKeyHex(): String = withContext(dispatcher) {
        try {
            ffiMintKeyHex()
        } catch (e: SyncException) {
            throw e.toRingError()
        } catch (_: InternalException) {
            throw RingError.Failed(INTERNAL_ERROR)
        }
    }

    override suspend fun isValidKeyHex(hex: String): Boolean = withContext(dispatcher) { ffiIsValidKeyHex(hex) }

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
            // Called from Rust worker threads: just hand the values over.
            override fun onProgress(stage: String, bytesLeft: ULong, eventsSynced: UInt) {
                onProgress(SyncProgress(stage, bytesLeft.toLong(), eventsSynced.toInt()))
            }
        }
        runRingSession(ring) { session ->
            val report = session.sync(dbPath, keyHex, listener)
            SyncResult(
                serial = report.serial,
                eventsSynced = report.eventsSynced.toInt(),
                inserted = report.inserted.toInt(),
                nextCursor = report.nextCursor.toLong(),
            )
        }
    }
}
