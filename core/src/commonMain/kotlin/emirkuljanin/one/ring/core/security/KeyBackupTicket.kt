package emirkuljanin.one.ring.core.security

import kotlin.concurrent.Volatile

/**
 * Hands the auth key to the one composable that may draw it (ring-safety skill → Key lifecycle).
 * App-scoped and in memory only. The key never enters a flow or UI state: the composable reads it
 * with [peek] while drawing. Whether a key still **needs** its first backup is a stored setting
 * (`PairedRingStore.keyNeedsBackup`), so losing this object loses nothing.
 */
class KeyBackupTicket {
    @Volatile private var secret: String? = null

    fun offer(keyHex: String) {
        secret = keyHex
    }

    fun peek(): String? = secret

    fun clear() {
        secret = null
    }

    override fun toString(): String = "KeyBackupTicket(key=$REDACTED_KEY)"
}
