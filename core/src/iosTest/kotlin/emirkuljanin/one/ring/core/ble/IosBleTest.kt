package emirkuljanin.one.ring.core.ble

import emirkuljanin.one.ring.core.platform.IosBlePermissions
import emirkuljanin.one.ring.core.platform.PermissionResult
import kotlinx.coroutines.test.runTest
import platform.CoreBluetooth.CBManagerAuthorizationDenied
import platform.CoreBluetooth.CBManagerAuthorizationNotDetermined
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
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
    fun withoutPermissionTheTransportFailsAtOnceAndNeverAsks() = runTest {
        // Only IosBlePermissions may trigger iOS's dialog; the transport must not touch Bluetooth here.
        val transport = IosRingTransport(IosBluetooth { CBManagerAuthorizationNotDetermined })

        assertFailsWith<TransportError.PermissionMissing> { transport.connect(RingTarget.Nearby) }
    }

    @Test
    fun anEarlierRefusalPointsToSettingsWithoutTouchingBluetooth() = runTest {
        val permissions = IosBlePermissions(IosBluetooth { CBManagerAuthorizationDenied })

        assertEquals(PermissionResult.Denied(permanently = true), permissions.ensureGranted())
    }
}
