package emirkuljanin.one.ring.ui.pairing

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.FindRingResult
import emirkuljanin.one.ring.core.data.InstallKeyResult
import emirkuljanin.one.ring.core.data.StoredKey
import emirkuljanin.one.ring.ui.bluetooth.RING_BUSY
import emirkuljanin.one.ring.ui.bluetooth.advice
import emirkuljanin.one.ring.ui.bluetooth.connectProblem

// Fixed texts: messages from the core can contain the ring's full serial.

private const val KEY_UNREADABLE =
    "This phone has a key for this ring that it can't read. Import the key from your backup first."

/** Only pairing may mention a reset: it's the one flow that needs a freshly reset ring. */
internal const val NOT_RESET_YET =
    "The ring didn't let this phone in. Accept the pairing request when the phone shows it. If it " +
        "didn't show one, the ring isn't factory-reset yet."

internal fun FindRingResult.toState(checklist: PairingUiState.Checklist): PairingUiState = when (this) {
    is FindRingResult.Found -> when (ring.storedKey) {
        StoredKey.Unreadable -> PairingUiState.Failed(KEY_UNREADABLE)
        else -> PairingUiState.Confirm(ring.serialTail, reusesKey = ring.storedKey == StoredKey.Present)
    }

    is FindRingResult.Failed -> checklist.copy(problem = connectProblem(error, NOT_RESET_YET))

    FindRingResult.Busy -> checklist.copy(problem = RING_BUSY)

    FindRingResult.Demo -> PairingUiState.DemoData
}

/** Every end of an install but a paired ring, which leads to the key backup. */
internal fun InstallKeyResult.toProblem(): PairingUiState = when (this) {
    is InstallKeyResult.Failed ->
        PairingUiState.Failed(installProblem(error, ringMayHaveKey), canTrySync = ringMayHaveKey)

    InstallKeyResult.DifferentRing ->
        PairingUiState.Failed("A different ring answered this time. Nothing was sent to it.")

    InstallKeyResult.KeyUnreadable -> PairingUiState.Failed(KEY_UNREADABLE)

    InstallKeyResult.Busy -> PairingUiState.Failed(RING_BUSY)

    InstallKeyResult.Demo -> PairingUiState.DemoData

    InstallKeyResult.Paired -> PairingUiState.BackUpKey
}

/** Why installing the key failed. [ringMayHaveKey]: it had already been sent. */
internal fun installProblem(error: RingError, ringMayHaveKey: Boolean): String {
    val reason = when {
        error is RingError.Interrupted -> "The link dropped."
        error is RingError.Transport -> "${error.advice()}."
        ringMayHaveKey -> "The ring didn't confirm the key. Is it factory-reset?"
        else -> "Something went wrong on this phone."
    }
    return if (ringMayHaveKey) {
        "$reason The key is saved on this phone, so trying again is safe."
    } else {
        "$reason Nothing was sent to the ring: try again."
    }
}
