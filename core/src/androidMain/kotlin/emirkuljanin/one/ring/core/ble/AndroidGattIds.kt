package emirkuljanin.one.ring.core.ble

import java.util.UUID

/** [OuraGatt]'s UUIDs as Android's type, plus what only Android's GATT API needs. */
internal object AndroidGattIds {
    val SERVICE: UUID = UUID.fromString(OuraGatt.SERVICE)
    val WRITE: UUID = UUID.fromString(OuraGatt.WRITE)
    val NOTIFY: List<UUID> = OuraGatt.NOTIFY.map(UUID::fromString)
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    /** Ask for the largest MTU; the ring settles around 247. iOS negotiates it by itself. */
    const val MTU = 517
}
