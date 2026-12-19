package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.RingCore

/**
 * Test double for [RingCore], shared by every module's tests.
 *
 * Tests run on the host JVM (and the iOS simulator in CI), so they use fakes, never
 * `RustRingCore`. The real FFI is covered by `cargo test` in rust/ and by on-device runs.
 * When you add a member to [RingCore], add it here too, with a configurable result and a
 * record of the calls.
 */
class FakeRingCore(
    var version: String = "ring-bridge 0.0.0-fake",
    var summary: String = "{\"nights\":[]}",
) : RingCore {
    var coreVersionCalls = 0
        private set

    /** Every `summaryJson` call as (dbPath, tzOffsetHours). */
    val summaryCalls = mutableListOf<Pair<String, Double>>()

    override suspend fun coreVersion(): String {
        coreVersionCalls++
        return version
    }

    override suspend fun summaryJson(dbPath: String, tzOffsetHours: Double): String {
        summaryCalls += dbPath to tzOffsetHours
        return summary
    }
}
