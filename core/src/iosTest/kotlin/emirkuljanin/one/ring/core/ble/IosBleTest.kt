package emirkuljanin.one.ring.core.ble

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith

/** What the simulator can check: it has no Bluetooth, so the link itself needs a real iPhone. */
class IosBleTest {
    @Test
    fun bytesSurviveTheTripThroughNSData() {
        val frame = ByteArray(Byte.MAX_VALUE * 2) { it.toByte() }

        assertContentEquals(frame, frame.toNSData().toByteArray())
        assertContentEquals(ByteArray(0), ByteArray(0).toNSData().toByteArray())
    }

    @Test
    fun withoutPermissionItFailsAtOnceAndNeverAsks() = runTest {
        // Only IosBlePermissions may trigger iOS's dialog; here the transport must not touch Bluetooth.
        val transport = IosRingTransport(IosBluetooth())

        assertFailsWith<TransportError.PermissionMissing> { transport.connect(RingTarget.Nearby) }
    }
}
