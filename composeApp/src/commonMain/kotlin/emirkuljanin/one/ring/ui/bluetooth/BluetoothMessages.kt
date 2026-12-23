package emirkuljanin.one.ring.ui.bluetooth

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.platform.PermissionResult

/** Bluetooth problems in words, each with what to do about it. Shared by all that connects. */
internal const val RING_BUSY = "The ring is busy with another task: try again in a moment"

/** On this phone's own ring both are real problems. */
internal const val LINK_DROPPED = "The link dropped: put the ring on its charger and try again"
internal const val LOST_BOND = "The phone lost its bond with the ring: pair it again"

internal const val NO_RING_KEY = "No key for this ring: import it if you saved it, or open Pair ring"

/** This phone has a key, but the ring holds another one, or none after a reset. */
internal const val KEY_REJECTED =
    "The ring doesn't accept this phone's key: import the one it has now, or pair it again if it was reset"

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

/** Why the ring couldn't be found or read. A fixed text, because core messages can contain the serial. */
internal fun connectProblem(error: RingError, refusedBond: String = REFUSED_BOND): String = when {
    // A refused or cancelled Bluetooth pairing ends the link in either way (ble-transport → Seen on hardware).
    error is RingError.Interrupted -> refusedBond

    error is RingError.Transport ->
        if (error.kind == RingError.Transport.Kind.BondRequired) refusedBond else error.advice()

    error is RingError.KeyRejected -> KEY_REJECTED

    error is RingError.NotBuiltYet -> "Coming in a later phase: ${error.capability.lowercase()}"

    error is RingError.Internal -> "Something went wrong on this phone: try again"

    else -> "Couldn't read the ring: put it on its charger and try again"
}

private const val REFUSED_BOND =
    "The ring didn't let this phone in. Keep it on its charger, accept the pairing request if the phone " +
        "shows one, and try again."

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
