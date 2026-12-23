package emirkuljanin.one.ring.ui.bluetooth

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.bluetooth_denied
import emirkuljanin.one.ring.ui.resources.bluetooth_denied_for_good
import emirkuljanin.one.ring.ui.resources.bluetooth_location_off
import emirkuljanin.one.ring.ui.resources.bluetooth_not_ready
import emirkuljanin.one.ring.ui.resources.bluetooth_off
import emirkuljanin.one.ring.ui.resources.bluetooth_permission_needed
import emirkuljanin.one.ring.ui.resources.error_not_built
import emirkuljanin.one.ring.ui.resources.error_on_this_phone
import emirkuljanin.one.ring.ui.resources.key_rejected
import emirkuljanin.one.ring.ui.resources.link_bluetooth_error
import emirkuljanin.one.ring.ui.resources.link_dropped
import emirkuljanin.one.ring.ui.resources.link_lost_bond
import emirkuljanin.one.ring.ui.resources.link_needs_bond
import emirkuljanin.one.ring.ui.resources.link_not_found
import emirkuljanin.one.ring.ui.resources.link_refused
import emirkuljanin.one.ring.ui.resources.link_timeout
import emirkuljanin.one.ring.ui.resources.no_ring_key
import emirkuljanin.one.ring.ui.resources.ring_busy
import emirkuljanin.one.ring.ui.resources.ring_not_read
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.uiText

/** Bluetooth problems in words, each with what to do about it. Shared by all that connects. */
internal val RING_BUSY = uiText(Res.string.ring_busy)

/** On this phone's own ring both are real problems. */
internal val LINK_DROPPED = uiText(Res.string.link_dropped)

/** Never advises pairing again: a ring with a key refuses phones without a bond (docs/ring-safety.md → Bonding). */
internal val LOST_BOND = uiText(Res.string.link_lost_bond)

internal val NO_RING_KEY = uiText(Res.string.no_ring_key)

/** This phone has a key, but the ring holds another one, or none after a reset. */
internal val KEY_REJECTED = uiText(Res.string.key_rejected)

private val TURN_ON_BLUETOOTH = uiText(Res.string.bluetooth_off)
private val TURN_ON_LOCATION = uiText(Res.string.bluetooth_location_off)
private val BLUETOOTH_NOT_READY = uiText(Res.string.bluetooth_not_ready)

/** Why nothing can connect yet, or null when everything is granted and on. */
internal fun PermissionResult.problem(): UiText? = when (this) {
    PermissionResult.Granted -> null

    is PermissionResult.Denied ->
        uiText(if (permanently) Res.string.bluetooth_denied_for_good else Res.string.bluetooth_denied)

    PermissionResult.LocationOff -> TURN_ON_LOCATION

    PermissionResult.BluetoothOff -> TURN_ON_BLUETOOTH

    PermissionResult.BluetoothNotReady -> BLUETOOTH_NOT_READY
}

/** Why the ring couldn't be found or read. A fixed text, because core messages can contain the serial. */
internal fun connectProblem(error: RingError, refusedBond: UiText = REFUSED_BOND): UiText = when {
    // A refused or cancelled Bluetooth pairing ends the link in either way (ble-transport → Seen on hardware).
    error is RingError.Interrupted -> refusedBond

    error is RingError.Transport ->
        if (error.kind == RingError.Transport.Kind.BondRequired) refusedBond else error.advice()

    error is RingError.KeyRejected -> KEY_REJECTED

    error is RingError.NotBuiltYet -> uiText(Res.string.error_not_built)

    error is RingError.Internal -> uiText(Res.string.error_on_this_phone)

    else -> uiText(Res.string.ring_not_read)
}

private val REFUSED_BOND = uiText(Res.string.link_refused)

/** A failed link. `BondRequired` means something different on each screen, so callers may replace it. */
internal fun RingError.Transport.advice(): UiText = when (kind) {
    RingError.Transport.Kind.BondRequired -> uiText(Res.string.link_needs_bond)
    RingError.Transport.Kind.NotFound -> uiText(Res.string.link_not_found)
    RingError.Transport.Kind.Timeout -> uiText(Res.string.link_timeout)
    RingError.Transport.Kind.PermissionMissing -> uiText(Res.string.bluetooth_permission_needed)
    RingError.Transport.Kind.BluetoothOff -> TURN_ON_BLUETOOTH
    RingError.Transport.Kind.BluetoothNotReady -> BLUETOOTH_NOT_READY
    RingError.Transport.Kind.LocationOff -> TURN_ON_LOCATION
    RingError.Transport.Kind.Gatt -> uiText(Res.string.link_bluetooth_error, message.orEmpty())
}
