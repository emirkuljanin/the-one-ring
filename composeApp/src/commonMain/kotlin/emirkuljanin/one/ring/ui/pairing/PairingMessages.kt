package emirkuljanin.one.ring.ui.pairing

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.FindRingResult
import emirkuljanin.one.ring.core.data.InstallKeyResult
import emirkuljanin.one.ring.core.data.KeyBackupResult
import emirkuljanin.one.ring.core.data.StoredKey
import emirkuljanin.one.ring.ui.bluetooth.RING_BUSY
import emirkuljanin.one.ring.ui.bluetooth.advice
import emirkuljanin.one.ring.ui.bluetooth.connectProblem
import emirkuljanin.one.ring.ui.key.STORAGE_SILENT

// Fixed texts: messages from the core can contain the ring's full serial.

private const val KEY_UNREADABLE =
    "This phone can't read its key for this ring any more. Nothing was sent to the ring. Try again to import or " +
        "replace the key."

private const val KEY_LOST =
    "This phone can't read your ring's key any more, and it was never backed up. If you did save it, or your " +
        "other phone has it, import it. Without it, the ring needs a factory reset and a new key, and the official " +
        "app can't reset a ring that uses this app's key."

private const val KEY_GONE =
    "This phone doesn't have your ring's key any more, and it was never backed up. If you did save it, import it."

/** Only pairing may mention a reset: it's the one flow that needs a freshly reset ring. */
internal const val NOT_RESET_YET =
    "The ring didn't let this phone in. Accept the pairing request when the phone shows it. If it " +
        "didn't show one, the ring isn't factory-reset yet."

internal fun FindRingResult.toState(checklist: PairingUiState.Checklist): PairingUiState = when (this) {
    is FindRingResult.Found -> when (storedKey) {
        StoredKey.Unreadable -> PairingUiState.KeyUnreadable(ring.serialTail)
        else -> PairingUiState.Confirm(ring.serialTail, storedKey)
    }

    is FindRingResult.Failed -> checklist.copy(problem = connectProblem(error, NOT_RESET_YET))

    FindRingResult.Busy -> checklist.copy(problem = RING_BUSY)

    FindRingResult.Demo -> PairingUiState.DemoData()
}

/** Every end of an install but a paired ring, which leads to the key backup. */
internal fun InstallKeyResult.toProblem(): PairingUiState = when (this) {
    is InstallKeyResult.Failed ->
        PairingUiState.Failed(installProblem(error, ringMayHaveKey), canTrySync = ringMayHaveKey)

    InstallKeyResult.DifferentRing ->
        PairingUiState.Failed("A different ring answered this time. Nothing was sent to it.")

    InstallKeyResult.KeyUnreadable -> PairingUiState.Failed(KEY_UNREADABLE)

    InstallKeyResult.Busy -> PairingUiState.Failed(RING_BUSY)

    InstallKeyResult.Demo -> PairingUiState.DemoData()

    InstallKeyResult.Paired -> PairingUiState.BackUpKey
}

/** The backup step. Nothing here asks for "your backup": the key has none yet. */
internal fun KeyBackupResult.toState(): PairingUiState = when (this) {
    is KeyBackupResult.Ready -> PairingUiState.BackUpKey

    KeyBackupResult.NoKey -> PairingUiState.KeyNotShown(KEY_GONE, canRetry = false)

    is KeyBackupResult.Failed -> when (error) {
        is RingError.Internal -> PairingUiState.KeyNotShown(STORAGE_SILENT, canRetry = true)
        else -> PairingUiState.KeyNotShown(KEY_LOST, canRetry = false)
    }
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
