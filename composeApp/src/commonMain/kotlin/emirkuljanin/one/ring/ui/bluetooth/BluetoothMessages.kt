package emirkuljanin.one.ring.ui.bluetooth

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.platform.PermissionResult

/** Bluetooth problems in words, each with what to do about it. Shared by Diagnostics, pairing and key import. */
internal const val RING_BUSY = "The ring is busy with another task: try again in a moment"

private const val TURN_ON_BLUETOOTH = "Turn on Bluetooth"
private const val TURN_ON_LOCATION = "Turn on Location: Android 11 and older need it for Bluetooth"
private const val BLUETOOTH_NOT_READY = "Bluetooth isn't ready: try again in a moment"

/** Why nothing can connect yet, or null when everything is granted and on. */
internal fun PermissionResult.problem(): String? = when (this) {
    PermissionResult.Granted -> null

    is PermissionResult.Denied ->
        "Bluetooth permission was denied" + if (permanently) ": allow it in the system settings" else ""

    PermissionResult.LocationOff -> TURN_ON_LOCATION

    PermissionResult.BluetoothOff -> TURN_ON_BLUETOOTH

    PermissionResult.BluetoothNotReady -> BLUETOOTH_NOT_READY
}

/** A failed link. `BondRequired` means something different on each screen, so callers may replace it. */
internal fun RingError.Transport.advice(): String = when (kind) {
    RingError.Transport.Kind.BondRequired -> "The ring needs a Bluetooth pairing with this phone"
    RingError.Transport.Kind.NotFound -> "No ring found: put it on its charger next to the phone"
    RingError.Transport.Kind.Timeout -> "The ring didn't answer in time: put it on its charger and try again"
    RingError.Transport.Kind.PermissionMissing -> "Bluetooth permission is needed"
    RingError.Transport.Kind.BluetoothOff -> TURN_ON_BLUETOOTH
    RingError.Transport.Kind.BluetoothNotReady -> BLUETOOTH_NOT_READY
    RingError.Transport.Kind.LocationOff -> TURN_ON_LOCATION
    RingError.Transport.Kind.Gatt -> "Bluetooth error ($message): try again"
}
