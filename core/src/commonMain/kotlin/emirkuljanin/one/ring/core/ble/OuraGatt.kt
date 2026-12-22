package emirkuljanin.one.ring.core.ble

/**
 * The Ring 5's GATT layout and scan rules (ble-transport skill → GATT layout, Recognising the ring).
 * UUIDs are strings here, because each platform has its own UUID class; they compare in any case.
 */
internal object OuraGatt {
    const val SERVICE = "98ED0001-A541-11E4-B6A0-0002A5D5C51B"
    const val WRITE = "98ED0002-A541-11E4-B6A0-0002A5D5C51B"

    /** All four notify characteristics; 0003 is the main channel. */
    val NOTIFY: List<String> = listOf("0003", "0004", "0005", "0006").map { "98ED$it-A541-11E4-B6A0-0002A5D5C51B" }

    /** The charging case advertises this; it can win the scan race and then rejects the auth key. */
    const val CHARGING_CASE = "8BC5888F-C577-4F5D-857F-377354093F13"

    /**
     * Whether a scan result is the ring: it advertises the Oura service, or its name contains "Oura"
     * (a reset ring may advertise no name). Anything that looks like the charging case is rejected.
     */
    fun isRing(name: String?, serviceUuids: Collection<String>): Boolean {
        val chargingCase =
            CHARGING_CASE isIn serviceUuids || name?.contains("charging case", ignoreCase = true) == true
        val ring = SERVICE isIn serviceUuids || name?.contains("Oura", ignoreCase = true) == true
        return ring && !chargingCase
    }

    /** 0003 must be among the notify characteristics [found]: without it every reply would be lost. */
    fun hasMainChannel(found: Collection<String>): Boolean = NOTIFY.first() isIn found

    private infix fun String.isIn(uuids: Collection<String>): Boolean = uuids.any { it.equals(this, ignoreCase = true) }
}
