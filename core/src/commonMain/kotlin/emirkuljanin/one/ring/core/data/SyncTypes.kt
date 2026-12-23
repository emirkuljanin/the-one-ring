package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.settings.SyncRunResult
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Who asked for a sync. The name is stored in `SyncStatusStore`, so renaming one makes older records unreadable. */
enum class SyncTrigger {
    /** The button and pull-to-refresh. */
    Manual,

    /** The app was opened ([OpenSync]). */
    AppOpened,

    /** Android's background worker. */
    Background,
}

/** The stages the UI shows (docs/product.md → Sync). Other progress strings are ignored. */
enum class SyncStage {
    Connecting,
    Preparing,
    SettingClock,
    Downloading,
    Recovering,
    ;

    companion object {
        /** The core's progress tag → a stage, or null for free-text diagnostics. */
        fun fromTag(tag: String): SyncStage? = when (tag) {
            "auth" -> Connecting
            "setup" -> Preparing
            "time" -> SettingClock
            "sync" -> Downloading
            "rebase" -> Recovering
            else -> null
        }
    }
}

/** How a sync run ended. Manual and background sync share it (docs/product.md → Background sync). */
sealed interface SyncOutcome {
    data class Success(
        val inserted: Int,
        val eventsSynced: Int,
    ) : SyncOutcome

    data class Skipped(val reason: SkipReason) : SyncOutcome

    data object PermissionMissing : SyncOutcome

    data class Failed(
        val error: RingError,
        val retryable: Boolean,
    ) : SyncOutcome

    enum class SkipReason { Demo, NotPaired, Busy }
}

/** What `SyncCoordinator` exposes to the UI. */
@OptIn(ExperimentalTime::class)
data class SyncState(
    val isSyncing: Boolean = false,
    val stage: SyncStage? = null,
    val eventsSynced: Int = 0,
    val lastOutcome: SyncOutcome? = null,
    val lastSyncAt: Instant? = null,
)

/** What `SyncStatusStore` keeps of it for Diagnostics. Key-free. */
fun SyncOutcome.toRunResult(): SyncRunResult = when (this) {
    is SyncOutcome.Success -> SyncRunResult(SyncRunResult.Kind.Synced, events = eventsSynced)

    is SyncOutcome.Skipped -> SyncRunResult(
        when (reason) {
            SyncOutcome.SkipReason.Demo -> SyncRunResult.Kind.SkippedDemo
            SyncOutcome.SkipReason.NotPaired -> SyncRunResult.Kind.SkippedNotPaired
            SyncOutcome.SkipReason.Busy -> SyncRunResult.Kind.SkippedBusy
        },
    )

    SyncOutcome.PermissionMissing -> SyncRunResult(SyncRunResult.Kind.PermissionMissing)

    is SyncOutcome.Failed -> SyncRunResult(SyncRunResult.Kind.Failed, detail = error.message.orEmpty())
}

private val RETRYABLE_LINK_ERRORS = setOf(
    RingError.Transport.Kind.BluetoothNotReady,
    RingError.Transport.Kind.NotFound,
    RingError.Transport.Kind.Timeout,
    RingError.Transport.Kind.Gatt,
)

/**
 * A sync failure → its outcome (docs/product.md → Sync, "Retry classification"). Retryable means a
 * later background run may succeed: link hiccups, busy storage, an interrupted or failed session.
 * Setup problems (no key or a rejected one, Bluetooth off, not bonded, not built yet) and internal
 * errors (a Rust panic, anything unexpected) wait for the user instead.
 * A key that can't be read is classified by the coordinator itself (never retryable).
 */
internal fun RingError.toSyncOutcome(): SyncOutcome {
    if (this is RingError.Transport && kind == RingError.Transport.Kind.PermissionMissing) {
        return SyncOutcome.PermissionMissing
    }
    val retryable = when (this) {
        is RingError.Transport -> kind in RETRYABLE_LINK_ERRORS

        is RingError.Storage -> retryable

        is RingError.Interrupted, is RingError.Failed -> true

        is RingError.Query, is RingError.NotPaired, is RingError.KeyRejected, is RingError.NotBuiltYet,
        is RingError.Internal,
        -> false
    }
    return SyncOutcome.Failed(this, retryable)
}
