package emirkuljanin.one.ring.ui.pairing

import emirkuljanin.one.ring.core.data.StoredKey
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.pairing_check_app_gone
import emirkuljanin.one.ring.ui.resources.pairing_check_charger
import emirkuljanin.one.ring.ui.resources.pairing_check_password_manager
import emirkuljanin.one.ring.ui.resources.pairing_check_reset
import emirkuljanin.one.ring.ui.text.UiText
import org.jetbrains.compose.resources.StringResource

/** The pairing checklist: all must be ticked (docs/product.md → Pairing flow). */
enum class PairingCheck(val label: StringResource) {
    RingReset(Res.string.pairing_check_reset),
    OfficialAppGone(Res.string.pairing_check_app_gone),
    OnCharger(Res.string.pairing_check_charger),
    PasswordManager(Res.string.pairing_check_password_manager),
}

/** Device → "Pair ring". It never holds the auth key. */
sealed interface PairingUiState {
    /** Until the settings are read: a moment, so nothing is shown. */
    data object Starting : PairingUiState

    /** Pairing needs the real ring. */
    data class DemoData(val problem: UiText? = null) : PairingUiState

    data class Checklist(
        val ticked: Set<PairingCheck> = emptySet(),
        val problem: UiText? = null,
    ) : PairingUiState {
        val canContinue: Boolean get() = ticked.size == PairingCheck.entries.size
    }

    data class Working(val message: UiText) : PairingUiState

    /** This phone can't read its key for the ring: import a copy, or go on to replace it. Nothing is lost yet. */
    data class KeyUnreadable(val serialTail: String) : PairingUiState

    /** The last stop before the ring changes. [storedKey]: what this phone has. An unreadable key gets replaced. */
    data class Confirm(
        val serialTail: String,
        val storedKey: StoredKey,
    ) : PairingUiState

    /** [canTrySync]: the ring may have accepted the key, and only a sync can tell. */
    data class Failed(
        val message: UiText,
        val canTrySync: Boolean = false,
    ) : PairingUiState

    /** The key on this phone has no backup yet, and is on offer in the ticket. */
    data object BackUpKey : PairingUiState

    /** The key needs its backup, but can't be shown. Without [canRetry] it's lost: import it, or pair a ring. */
    data class KeyNotShown(
        val problem: UiText,
        val canRetry: Boolean,
    ) : PairingUiState

    data object Done : PairingUiState
}
