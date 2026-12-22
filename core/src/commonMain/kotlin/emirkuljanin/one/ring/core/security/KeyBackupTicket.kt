package emirkuljanin.one.ring.core.security

import kotlin.concurrent.Volatile

/**
 * Hands the auth key to the one composable that may draw it (ring-safety skill → Key lifecycle).
 * App-scoped and in memory only. The key never enters a flow or UI state: the composable reads it
 * with [peek] while drawing. Whether a key still **needs** its first backup is a stored setting
 * (`PairedRingStore.keyNeedsBackup`), so losing this object loses nothing.
 */
class KeyBackupTicket {
    private class Held(
        val offer: KeyOffer,
        val keyHex: String,
    ) {
        override fun toString(): String = REDACTED_KEY
    }

    @Volatile private var held: Held? = null

    /** Replaces what was on offer. The answer is what [withdraw] needs. */
    fun offer(keyHex: String): KeyOffer = KeyOffer().also { held = Held(it, keyHex) }

    fun peek(): String? = held?.keyHex

    /** Only takes back its own [offer]: a screen that is fading out can't hide the key from the next one. */
    fun withdraw(offer: KeyOffer) {
        if (held?.offer === offer) held = null
    }

    fun clear() {
        held = null
    }

    override fun toString(): String = "KeyBackupTicket(key=$REDACTED_KEY)"
}

/** Stands for one [KeyBackupTicket.offer]. It doesn't hold the key. */
class KeyOffer
