package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.security.KeyOffer
import emirkuljanin.one.ring.core.security.redactId
import emirkuljanin.one.ring.core.security.redactSerial

/** A ring that answered, before anything is installed on it. Redacted when printed. */
data class FoundRing(
    val serial: String,
    val peripheralId: String,
) {
    /** "…1234", for the UI. */
    val serialTail: String get() = redactSerial(serial)

    override fun toString(): String = "FoundRing(serial=$serialTail, peripheralId=${redactId(peripheralId)})"
}

/** Whether this phone already holds a key for a ring. */
enum class StoredKey {
    None,

    /** Pairing installs this one again instead of a new one. */
    Present,

    /** There is an entry, but it can't be decrypted. Only an import or a new key the user agreed to replaces it. */
    Unreadable,
}

sealed interface FindRingResult {
    data class Found(
        val ring: FoundRing,
        val storedKey: StoredKey,
    ) : FindRingResult

    data class Failed(val error: RingError) : FindRingResult

    /** Another task holds the ring link. */
    data object Busy : FindRingResult

    /** Pairing isn't available with demo data. */
    data object Demo : FindRingResult
}

sealed interface InstallKeyResult {
    /** The ring accepted the key and authenticated with it. The key needs its first backup now. */
    data object Paired : InstallKeyResult

    /**
     * [ringMayHaveKey]: the key was saved on this phone and sent, so the ring may hold it. Trying again is
     * safe (same key), and if the ring did accept it, a sync works too. When false, nothing was sent.
     */
    data class Failed(
        val error: RingError,
        val ringMayHaveKey: Boolean,
    ) : InstallKeyResult

    /** Another ring answered than the one the user confirmed. Nothing was sent. */
    data object DifferentRing : InstallKeyResult

    /** This phone's key for the ring can't be read, and nobody agreed to replace it. Nothing was sent. */
    data object KeyUnreadable : InstallKeyResult

    data object Busy : InstallKeyResult

    data object Demo : InstallKeyResult
}

/** An install outlives the screen that started it, so its progress and result live in the repository. */
sealed interface Installation {
    data object Running : Installation

    data class Ended(val result: InstallKeyResult) : Installation
}

sealed interface ImportKeyResult {
    data class Imported(val serialTail: String) : ImportKeyResult

    /** Not 32 hex characters. */
    data object InvalidKey : ImportKeyResult

    /** A different (or unreadable) key is stored for this ring. Ask, then import with `replace`. */
    data object NeedsReplace : ImportKeyResult

    /** A key is being installed right now: changing it could lose the one the ring gets. */
    data object Busy : ImportKeyResult

    data class Failed(val error: RingError) : ImportKeyResult
}

sealed interface KeyBackupResult {
    /** The key is on offer in the `KeyBackupTicket`, until [offer] is withdrawn. */
    data class Ready(val offer: KeyOffer) : KeyBackupResult

    data object NoKey : KeyBackupResult

    data class Failed(val error: RingError) : KeyBackupResult
}
