package emirkuljanin.one.ring.core.ble

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.platform.PermissionResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** What iOS's Bluetooth states mean for the user, before connecting and while connecting. */
class BluetoothStateTest {
    @Test
    fun onMeansGoAhead() {
        assertEquals(PermissionResult.Granted, BluetoothState.On.toPermissionResult())
        assertNull(BluetoothState.On.toTransportError())
    }

    @Test
    fun offAsksForBluetooth() {
        assertEquals(PermissionResult.BluetoothOff, BluetoothState.Off.toPermissionResult())
        assertIs<TransportError.BluetoothOff>(BluetoothState.Off.toTransportError())
    }

    @Test
    fun aRefusalIsPermanentBecauseIosAsksOnlyOnce() {
        assertEquals(PermissionResult.Denied(permanently = true), BluetoothState.Unauthorized.toPermissionResult())
        assertIs<TransportError.PermissionMissing>(BluetoothState.Unauthorized.toTransportError())
    }

    @Test
    fun startingUpIsNotTheSameAsOff() {
        assertEquals(PermissionResult.BluetoothNotReady, BluetoothState.NotReady.toPermissionResult())
        val error = assertIs<TransportError.BluetoothNotReady>(BluetoothState.NotReady.toTransportError())
        assertEquals(
            RingError.Transport.Kind.BluetoothNotReady,
            assertIs<RingError.Transport>(error.toRingError()).kind,
        )
    }
}
