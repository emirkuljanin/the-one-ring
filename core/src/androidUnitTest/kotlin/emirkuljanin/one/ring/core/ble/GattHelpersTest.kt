package emirkuljanin.one.ring.core.ble

import android.bluetooth.BluetoothStatusCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The small decisions GattLink makes from what Android reports. Plain JVM. */
class GattHelpersTest {
    private val main = OuraGatt.NOTIFY[0]
    private val others = OuraGatt.NOTIFY.drop(1)

    @Test
    fun theMainChannelIsRequiredTheOthersAreNot() {
        assertTrue(hasMainChannel(OuraGatt.NOTIFY))
        assertTrue("0003 alone is enough", hasMainChannel(listOf(main)))
        assertTrue("in any order", hasMainChannel(others + main))
        assertFalse("without 0003 every reply would be lost", hasMainChannel(others))
        assertFalse(hasMainChannel(emptyList()))
    }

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
