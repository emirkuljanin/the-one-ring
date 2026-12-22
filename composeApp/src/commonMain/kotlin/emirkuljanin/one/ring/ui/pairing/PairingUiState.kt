package emirkuljanin.one.ring.ui.pairing

/** The pairing checklist: all must be ticked (docs/product.md → Pairing flow). */
enum class PairingCheck(val label: String) {
    RingReset("Ring was factory-reset in the official Oura app"),
    OfficialAppGone("Official app uninstalled"),
    OnCharger("Ring is on its charger"),
    BothPhones("Both phones are bonding now: Pixel and iPhone"),
}

/** Device → "Pair ring". It never holds the auth key. */
sealed interface PairingUiState {
    /** Until the settings are read: a moment, so nothing is shown. */
    data object Starting : PairingUiState

    /** Pairing needs the real ring. */
    data class DemoData(val problem: String? = null) : PairingUiState

    data class Checklist(
        val ticked: Set<PairingCheck> = emptySet(),
        val problem: String? = null,
    ) : PairingUiState {
        val canContinue: Boolean get() = ticked.size == PairingCheck.entries.size
    }

    data class Working(val message: String) : PairingUiState

    /** The last stop before the ring changes. [reusesKey]: this phone already has a key for it. */
    data class Confirm(
        val serialTail: String,
        val reusesKey: Boolean,
    ) : PairingUiState

    /** [canTrySync]: the ring may have accepted the key, and only a sync can tell. */
    data class Failed(
        val message: String,
        val canTrySync: Boolean = false,
    ) : PairingUiState

    /** The key on this phone has no backup yet, and is on offer in the ticket. */
    data object BackUpKey : PairingUiState

    /** The key needs its backup, but can't be shown. Without [canRetry] it's lost: import it, or pair a ring. */
    data class KeyNotShown(
        val problem: String,
        val canRetry: Boolean,
    ) : PairingUiState

    data object Done : PairingUiState
}
