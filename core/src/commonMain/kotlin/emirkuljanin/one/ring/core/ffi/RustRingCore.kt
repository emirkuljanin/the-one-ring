package emirkuljanin.one.ring.core.ffi

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.ffi.bindings.coreVersion as ffiCoreVersion
import emirkuljanin.one.ring.core.ffi.bindings.summaryJson as ffiSummaryJson
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [RingCore] backed by the Rust `ring-bridge` crate through Gobley-generated bindings.
 *
 * This is common code: Gobley generates the bindings for every target (JNA on
 * Android, cinterop on iOS), so one implementation serves both platforms. Only this
 * package may import `...ffi.bindings`. Map binding types to our own types here.
 */
class RustRingCore(
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : RingCore {
    override suspend fun coreVersion(): String = withContext(dispatcher) { ffiCoreVersion() }

    override suspend fun summaryJson(dbPath: String, tzOffsetHours: Double): String =
        withContext(dispatcher) { ffiSummaryJson(dbPath, tzOffsetHours) }
}
