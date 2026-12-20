package emirkuljanin.one.ring.core

import emirkuljanin.one.ring.core.security.redactKey
import emirkuljanin.one.ring.core.security.redactSerial

/**
 * What a successful [RingCore.pair] installed. [keyHex] is the only copy of the ring's key:
 * store it in `KeyVault` first (ring-safety skill → Key lifecycle). [toString] never prints it.
 */
class PairResult(
    val serial: String,
    val keyHex: String,
    val minted: Boolean,
) {
    override fun toString(): String =
        "PairResult(serial=${redactSerial(serial)}, keyHex=${redactKey(keyHex)}, minted=$minted)"
}

/** What a finished [RingCore.sync] did. */
data class SyncResult(
    val serial: String,
    val eventsSynced: Int,
    val inserted: Int,
    val nextCursor: Long,
) {
    override fun toString(): String =
        "SyncResult(serial=${redactSerial(serial)}, eventsSynced=$eventsSynced, inserted=$inserted)"
}

/**
 * Progress from a running sync. [stage] is the core's short tag ("auth", "setup", "time",
 * "sync", "rebase") or free-text diagnostics. [bytesLeft] is the ring's count of event bytes
 * still to send (0 = unknown or done); [eventsSynced] counts events pulled so far.
 */
data class SyncProgress(
    val stage: String,
    val bytesLeft: Long,
    val eventsSynced: Int,
)
