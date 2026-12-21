package emirkuljanin.one.ring.core.ble

import emirkuljanin.one.ring.core.RingError
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TransportTest {
    @Test
    fun aDroppedLinkIsAnInterruptionNotABluetoothError() {
        val error = TransportError.Gatt(TransportError.LINK, 19).toRingError()

        assertIs<RingError.Interrupted>(error)
    }

    @Test
    fun otherGattErrorsStayTransportErrors() {
        val error = assertIs<RingError.Transport>(TransportError.Gatt("write", 3).toRingError())

        assertEquals(RingError.Transport.Kind.Gatt, error.kind)
    }

    @Test
    fun theLinkGateLetsOneHolderInAtATime() = runTest {
        val gate = RingLinkGate()
        val release = CompletableDeferred<Unit>()
        val first = async { gate.tryWithLink { release.await() } }
        runCurrent()

        assertTrue(gate.isBusy)
        assertNull(gate.tryWithLink { "second" }, "a second caller is turned away, not queued")

        release.complete(Unit)
        first.await()
        assertFalse(gate.isBusy)
        assertEquals("third", gate.tryWithLink { "third" })
    }
}
