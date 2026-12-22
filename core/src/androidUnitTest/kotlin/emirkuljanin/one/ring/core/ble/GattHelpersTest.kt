package emirkuljanin.one.ring.core.ble

import android.bluetooth.BluetoothStatusCodes
import org.junit.Assert.assertEquals
import org.junit.Test

/** The small decisions GattLink makes from what Android reports. Plain JVM. */
class GattHelpersTest {
    @Test
    fun anApi33StatusCodeSaysWhetherToRetry() {
        assertEquals(GattStart.Accepted, statusToStart(BluetoothStatusCodes.SUCCESS))
        assertEquals(GattStart.Busy, statusToStart(BluetoothStatusCodes.ERROR_GATT_WRITE_REQUEST_BUSY))
        assertEquals(
            GattStart.Refused(BluetoothStatusCodes.ERROR_PROFILE_SERVICE_NOT_BOUND),
            statusToStart(BluetoothStatusCodes.ERROR_PROFILE_SERVICE_NOT_BOUND),
        )
    }
}
