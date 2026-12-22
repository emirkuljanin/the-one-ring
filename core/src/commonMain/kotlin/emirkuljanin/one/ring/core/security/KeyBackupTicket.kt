package emirkuljanin.one.ring.core.security

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.concurrent.Volatile

/** Why the key is on offer. */
enum class KeyBackupReason {
    /** A new key was just installed: it stays on offer until the user says it's saved. */
    JustPaired,

    /** The user asked to see it again (Device → "Back up ring key"). */
    OnRequest,
}

/**
 * Hands the auth key to the one screen that may show it (ring-safety skill → Key lifecycle).
 * App-scoped and in memory only, so it survives rotation but not process death, which is harmless:
 * the key itself is in [KeyVault]. Observers only learn **that** a key is on offer ([pending]);
 * the composable reads it with [peek] while drawing. The key never enters a flow or UI state.
 */
class KeyBackupTicket {
    @Volatile private var secret: String? = null
    private val _pending = MutableStateFlow<KeyBackupReason?>(null)

    val pending: StateFlow<KeyBackupReason?> = _pending.asStateFlow()

    fun offer(keyHex: String, reason: KeyBackupReason) {
        secret = keyHex
        _pending.value = reason
    }

    fun peek(): String? = secret

    fun clear() {
        _pending.value = null
        secret = null
    }

    override fun toString(): String = "KeyBackupTicket(pending=${pending.value}, key=$REDACTED_KEY)"
}
