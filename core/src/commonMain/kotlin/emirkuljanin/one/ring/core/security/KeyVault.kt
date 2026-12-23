package emirkuljanin.one.ring.core.security

import emirkuljanin.one.ring.core.RingError

/**
 * The only place the ring's auth key lives (AGENTS.md non-negotiable 2, ring-safety skill).
 * - Android: an AES-256-GCM key in AndroidKeyStore wraps it ([AndroidKeyVault] in androidMain).
 * - iOS: a Keychain generic password ([IosKeyVault] in iosMain).
 *
 * The key is passed straight through: callers keep it only in a local variable.
 */
interface KeyVault {
    /** Stores (or replaces) the key for [serial]. Throws [RingError.Failed] if the platform store fails. */
    suspend fun store(serial: String, keyHex: String)

    /**
     * The stored key for [serial], or null if there is none. Throws [RingError.Failed] when an
     * entry exists but is certainly unreadable (tampered, or encrypted with a key the phone no longer
     * has): the user may then replace it. Throws [RingError.Interrupted] for every other problem, because
     * the entry may still be fine (try again).
     */
    suspend fun load(serial: String): String?

    /** Deletes the key for [serial]. Hard stop 3: only with the owner's OK. */
    suspend fun delete(serial: String)
}

/** Both platforms' message for an entry that can never be read. The Device screen shows it when a sync fails. */
internal const val UNREADABLE_KEY = "couldn't read the stored ring key: import it if you saved it, or open Pair ring"

/** Production stand-in where no platform vault is wired yet. */
class UnavailableKeyVault : KeyVault {
    override suspend fun store(serial: String, keyHex: String): Unit = throw RingError.NotBuiltYet("Key storage")

    override suspend fun load(serial: String): String? = throw RingError.NotBuiltYet("Key storage")

    override suspend fun delete(serial: String): Unit = throw RingError.NotBuiltYet("Key storage")
}
