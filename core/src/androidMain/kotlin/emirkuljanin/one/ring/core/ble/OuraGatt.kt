package emirkuljanin.one.ring.core.ble

import java.util.UUID

/** The Ring 5's GATT layout and scan rules (ble-transport skill → GATT layout, Recognising the ring). */
internal object OuraGatt {
    val SERVICE: UUID = UUID.fromString("98ED0001-A541-11E4-B6A0-0002A5D5C51B")
    val WRITE: UUID = UUID.fromString("98ED0002-A541-11E4-B6A0-0002A5D5C51B")

    /** All four notify characteristics; 0003 is the main channel. */
    val NOTIFY: List<UUID> = listOf("0003", "0004", "0005", "0006").map {
        UUID.fromString("98ED$it-A541-11E4-B6A0-0002A5D5C51B")
    }
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    /** The charging case advertises this; it can win the scan race and then rejects the auth key. */
    val CHARGING_CASE: UUID = UUID.fromString("8BC5888F-C577-4F5D-857F-377354093F13")

    /** Ask for the largest MTU; the ring settles around 247. */
    const val MTU = 517

    /**
     * Whether a scan result is the ring: it advertises the Oura service, or its name contains "Oura"
     * (a reset ring may advertise no name). Anything that looks like the charging case is rejected.
     */
    fun isRing(name: String?, serviceUuids: Collection<UUID>): Boolean {
        val chargingCase = CHARGING_CASE in serviceUuids || name?.contains("charging case", ignoreCase = true) == true
        val ring = SERVICE in serviceUuids || name?.contains("Oura", ignoreCase = true) == true
        return ring && !chargingCase
    }
}
