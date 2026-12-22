package emirkuljanin.one.ring.core.ble

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The scan rules and the channel check (ble-transport skill → Recognising the ring). No Bluetooth needed. */
class OuraGattTest {
    private val battery = "180F" // iOS reports standard services by their short form

    @Test
    fun theOuraServiceOrNameIdentifiesTheRing() {
        assertTrue(OuraGatt.isRing(null, listOf(OuraGatt.SERVICE)))
        assertTrue(OuraGatt.isRing("Oura Ring 5", emptyList()), "the first packet may carry no service")
        assertTrue(OuraGatt.isRing("OURA", listOf(battery)))
    }

    @Test
    fun uuidsMatchInAnyCase() {
        // Android's UUID.toString() is lower case, iOS's UUIDString is upper case.
        assertTrue(OuraGatt.isRing(null, listOf(OuraGatt.SERVICE.lowercase())))
        assertFalse(OuraGatt.isRing("Oura", listOf(OuraGatt.CHARGING_CASE.lowercase())))
        assertTrue(OuraGatt.hasMainChannel(OuraGatt.NOTIFY.map { it.lowercase() }))
    }

    @Test
    fun theChargingCaseIsNeverTheRing() {
        assertFalse(OuraGatt.isRing("Oura", listOf(OuraGatt.CHARGING_CASE)))
        assertFalse(OuraGatt.isRing("Oura Charging Case", listOf(OuraGatt.SERVICE)))
    }

    @Test
    fun otherDevicesAreIgnored() {
        assertFalse(OuraGatt.isRing("Pixel Buds", listOf(battery)))
        assertFalse(OuraGatt.isRing(null, emptyList()))
    }

    @Test
    fun thereAreFourNotifyChannelsAndTheMainOneComesFirst() {
        assertEquals(4, OuraGatt.NOTIFY.size)
        assertEquals("98ED0003-A541-11E4-B6A0-0002A5D5C51B", OuraGatt.NOTIFY.first())
    }

    @Test
    fun theMainChannelIsRequiredTheOthersAreNot() {
        val main = OuraGatt.NOTIFY.first()
        val others = OuraGatt.NOTIFY.drop(1)

        assertTrue(OuraGatt.hasMainChannel(listOf(main)), "0003 alone is enough")
        assertTrue(OuraGatt.hasMainChannel(others + main), "in any order")
        assertFalse(OuraGatt.hasMainChannel(others), "without 0003 every reply would be lost")
        assertFalse(OuraGatt.hasMainChannel(emptyList()))
    }
}
