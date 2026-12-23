package emirkuljanin.one.ring.ui.device

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.SyncOutcome
import emirkuljanin.one.ring.core.data.SyncStage
import emirkuljanin.one.ring.ui.bluetooth.KEY_REJECTED
import emirkuljanin.one.ring.ui.bluetooth.LOST_BOND
import emirkuljanin.one.ring.ui.bluetooth.NO_RING_KEY
import emirkuljanin.one.ring.ui.bluetooth.RING_BUSY
import emirkuljanin.one.ring.ui.bluetooth.advice
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.error_not_built
import emirkuljanin.one.ring.ui.resources.error_sync
import emirkuljanin.one.ring.ui.resources.error_sync_broke_off
import emirkuljanin.one.ring.ui.resources.error_sync_link
import emirkuljanin.one.ring.ui.resources.error_sync_retry
import emirkuljanin.one.ring.ui.resources.sync_demo
import emirkuljanin.one.ring.ui.resources.sync_done
import emirkuljanin.one.ring.ui.resources.sync_needs_permission
import emirkuljanin.one.ring.ui.resources.sync_no_ring
import emirkuljanin.one.ring.ui.resources.sync_stage_clock
import emirkuljanin.one.ring.ui.resources.sync_stage_connecting
import emirkuljanin.one.ring.ui.resources.sync_stage_downloading
import emirkuljanin.one.ring.ui.resources.sync_stage_preparing
import emirkuljanin.one.ring.ui.resources.sync_stage_recovering
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.uiText

internal fun SyncStage.label(): UiText = uiText(
    when (this) {
        SyncStage.Connecting -> Res.string.sync_stage_connecting
        SyncStage.Preparing -> Res.string.sync_stage_preparing
        SyncStage.SettingClock -> Res.string.sync_stage_clock
        SyncStage.Downloading -> Res.string.sync_stage_downloading
        SyncStage.Recovering -> Res.string.sync_stage_recovering
    },
)

/** The last run's outcome in words (docs/product.md → Sync). Never includes the key. */
internal fun outcomeMessage(outcome: SyncOutcome): UiText = when (outcome) {
    is SyncOutcome.Success -> uiText(Res.string.sync_done, outcome.eventsSynced)

    is SyncOutcome.Skipped -> when (outcome.reason) {
        SyncOutcome.SkipReason.NotPaired -> uiText(Res.string.sync_no_ring)
        SyncOutcome.SkipReason.Demo -> uiText(Res.string.sync_demo)
        SyncOutcome.SkipReason.Busy -> RING_BUSY
    }

    SyncOutcome.PermissionMissing -> uiText(Res.string.sync_needs_permission)

    is SyncOutcome.Failed -> failureMessage(outcome.error, outcome.retryable)
}

private fun failureMessage(error: RingError, retryable: Boolean): UiText = when (error) {
    is RingError.NotBuiltYet -> uiText(Res.string.error_not_built)

    is RingError.NotPaired -> NO_RING_KEY

    is RingError.KeyRejected -> KEY_REJECTED

    is RingError.Transport -> uiText(
        Res.string.error_sync_link,
        // Only a paired ring is synced.
        if (error.kind == RingError.Transport.Kind.BondRequired) LOST_BOND else error.advice(),
    )

    is RingError.Interrupted -> uiText(Res.string.error_sync_broke_off, error.reason)

    else -> uiText(if (retryable) Res.string.error_sync_retry else Res.string.error_sync, error.message.orEmpty())
}
