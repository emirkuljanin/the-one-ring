package emirkuljanin.one.ring.ui.pairing

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.ui.bluetooth.advice

// Fixed texts: messages from the core can contain the ring's full serial.

/** Why the ring couldn't be found or read. Nothing changed on it. */
internal fun findProblem(error: RingError): String = when {
    // A refused or cancelled Bluetooth pairing ends the link in either way (ble-transport → Seen on hardware).
    error.isRefusedBond() ->
        "The ring didn't let this phone in. Accept the pairing request when the phone shows it. If it " +
            "didn't show one, the ring isn't factory-reset yet."

    error is RingError.Transport -> error.advice()

    error is RingError.NotBuiltYet -> "Coming in a later phase: ${error.capability.lowercase()}"

    else -> "Couldn't read the ring: put it on its charger and try again"
}

/** Why installing the key failed. [keySaved]: it happened after the key was stored on this phone. */
internal fun installProblem(error: RingError, keySaved: Boolean): String {
    val reason = when {
        error is RingError.Interrupted -> "The link dropped."
        error is RingError.Transport -> "${error.advice()}."
        keySaved -> "The ring didn't confirm the key. Is it factory-reset?"
        else -> "Something went wrong on this phone."
    }
    return if (keySaved) {
        "$reason The key is saved on this phone, so trying again is safe."
    } else {
        "$reason Nothing was sent to the ring: try again."
    }
}

private fun RingError.isRefusedBond(): Boolean = this is RingError.Interrupted ||
    (this is RingError.Transport && kind == RingError.Transport.Kind.BondRequired)
