package emirkuljanin.one.ring.core.ffi

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ffi.bindings.SyncException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The binding's errors are plain Kotlin classes, so this needs no native library. */
class SyncExceptionMappingTest {
    @Test
    fun aRejectedKeyIsItsOwnError() {
        assertEquals(RingError.KeyRejected, SyncException.KeyRejected().toRingError())
        assertIs<RingError.Failed>(SyncException.Failed("no answer").toRingError())
        assertIs<RingError.Interrupted>(SyncException.Interrupted("dropped").toRingError())
    }
}
