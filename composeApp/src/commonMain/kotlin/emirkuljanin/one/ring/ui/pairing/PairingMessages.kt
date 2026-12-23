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
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.pairing_key_gone
import emirkuljanin.one.ring.ui.resources.pairing_key_is_saved
import emirkuljanin.one.ring.ui.resources.pairing_key_lost
import emirkuljanin.one.ring.ui.resources.pairing_key_unreadable
import emirkuljanin.one.ring.ui.resources.pairing_link_dropped
import emirkuljanin.one.ring.ui.resources.pairing_link_problem
import emirkuljanin.one.ring.ui.resources.pairing_not_confirmed
import emirkuljanin.one.ring.ui.resources.pairing_not_reset
import emirkuljanin.one.ring.ui.resources.pairing_nothing_sent
import emirkuljanin.one.ring.ui.resources.pairing_other_ring
import emirkuljanin.one.ring.ui.resources.pairing_phone_problem
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.uiText

// Fixed texts: messages from the core can contain the ring's full serial.

private val KEY_UNREADABLE = uiText(Res.string.pairing_key_unreadable)

private val KEY_LOST = uiText(Res.string.pairing_key_lost)

private val KEY_GONE = uiText(Res.string.pairing_key_gone)

/** Only pairing may mention a reset: it's the one flow that needs a freshly reset ring. */
internal val NOT_RESET_YET = uiText(Res.string.pairing_not_reset)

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
        PairingUiState.Failed(uiText(Res.string.pairing_other_ring))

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
internal fun installProblem(error: RingError, ringMayHaveKey: Boolean): UiText {
    val reason = when {
        error is RingError.Interrupted -> uiText(Res.string.pairing_link_dropped)
        error is RingError.Transport -> uiText(Res.string.pairing_link_problem, error.advice())
        ringMayHaveKey -> uiText(Res.string.pairing_not_confirmed)
        else -> uiText(Res.string.pairing_phone_problem)
    }
    return uiText(if (ringMayHaveKey) Res.string.pairing_key_is_saved else Res.string.pairing_nothing_sent, reason)
}
