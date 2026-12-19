package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.RingCore

/**
 * Test double for [RingCore], shared by every module's tests.
 *
 * Tests run on the host JVM, where the Android-built Rust library can't load, so they
 * use fakes, never `RustRingCore`. The real FFI is covered by `cargo test` in rust/
 * and by on-device runs. When you add a member to [RingCore], add it here too, with
 * a configurable result and a call counter.
 */
class FakeRingCore(
    var version: String = "ring-bridge 0.0.0-fake",
) : RingCore {
    var coreVersionCalls = 0
        private set

    override suspend fun coreVersion(): String {
        coreVersionCalls++
        return version
    }
}
