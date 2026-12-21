package emirkuljanin.one.ring.core.ble

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

/** The scan rules (ble-transport skill → Recognising the ring). Plain JVM: no Bluetooth needed. */
class OuraGattTest {
    private val other = UUID.fromString("0000180F-0000-1000-8000-00805F9B34FB")

    @Test
    fun theOuraServiceOrNameIdentifiesTheRing() {
        assertTrue(OuraGatt.isRing(null, listOf(OuraGatt.SERVICE)))
        assertTrue(
            "a reset ring may advertise no service in the first packet",
            OuraGatt.isRing("Oura Ring 5", emptyList()),
        )
        assertTrue(OuraGatt.isRing("OURA", listOf(other)))
    }

    @Test
    fun theChargingCaseIsNeverTheRing() {
        assertFalse(OuraGatt.isRing("Oura", listOf(OuraGatt.CHARGING_CASE)))
        assertFalse(OuraGatt.isRing("Oura Charging Case", listOf(OuraGatt.SERVICE)))
    }

    @Test
    fun otherDevicesAreIgnored() {
        assertFalse(OuraGatt.isRing("Pixel Buds", listOf(other)))
        assertFalse(OuraGatt.isRing(null, emptyList()))
    }

    @Test
    fun allFourNotifyCharacteristicsAreSubscribed() {
        assertTrue(OuraGatt.NOTIFY.size == 4)
        assertTrue(OuraGatt.NOTIFY.first() == UUID.fromString("98ED0003-A541-11E4-B6A0-0002A5D5C51B"))
    }
}
