package emirkuljanin.one.ring.ui.status

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.settings.SyncRecord
import emirkuljanin.one.ring.core.settings.SyncRunResult
import emirkuljanin.one.ring.core.settings.SyncStatusStore
import emirkuljanin.one.ring.core.settings.SyncTrigger
import emirkuljanin.one.ring.ui.components.everyMinute
import emirkuljanin.one.ring.ui.components.lastSyncLabel
import emirkuljanin.one.ring.ui.components.whileOnScreen
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.run_app_opened
import emirkuljanin.one.ring.ui.resources.run_background
import emirkuljanin.one.ring.ui.resources.run_failed
import emirkuljanin.one.ring.ui.resources.run_manual
import emirkuljanin.one.ring.ui.resources.run_no_permission
import emirkuljanin.one.ring.ui.resources.run_skipped_busy
import emirkuljanin.one.ring.ui.resources.run_skipped_demo
import emirkuljanin.one.ring.ui.resources.run_skipped_not_paired
import emirkuljanin.one.ring.ui.resources.sync_done
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.joined
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Diagnostics → "Last sync run" and the background runs. The only place that shows what an unattended sync did. */
@OptIn(ExperimentalTime::class)
class SyncRunViewModel(
    statusStore: SyncStatusStore,
    private val clock: Clock,
    private val timeZone: TimeZone,
) : ViewModel() {
    val state: StateFlow<SyncRunUiState> =
        combine(
            statusStore.last,
            statusStore.lastBackground,
            statusStore.lastFailedBackground,
            everyMinute(),
        ) { last, background, failed, _ -> toUiState(last, background, failed) }
            .stateIn(viewModelScope, whileOnScreen, SyncRunUiState.Loading)

    private fun toUiState(last: SyncRecord?, background: SyncRecord?, failed: SyncRecord?): SyncRunUiState {
        if (last == null) return SyncRunUiState.Empty
        return SyncRunUiState.Content(
            last = SyncRunUiState.Run(listOf(last.trigger.label(), last.time()).joined(" · "), last.result.label()),
            background = background?.toRun(),
            failedBackground = failed?.takeIf { it != background }?.toRun(),
        )
    }

    private fun SyncRecord.toRun() = SyncRunUiState.Run(time(), result.label())

    private fun SyncRecord.time(): UiText = lastSyncLabel(at, clock.now(), timeZone)
}

private fun SyncTrigger.label(): UiText = uiText(
    when (this) {
        SyncTrigger.Manual -> Res.string.run_manual
        SyncTrigger.AppOpened -> Res.string.run_app_opened
        SyncTrigger.Background -> Res.string.run_background
    },
)

private fun SyncRunResult.label(): UiText = when (kind) {
    SyncRunResult.Kind.Synced -> uiText(Res.string.sync_done, events)
    SyncRunResult.Kind.SkippedDemo -> uiText(Res.string.run_skipped_demo)
    SyncRunResult.Kind.SkippedNotPaired -> uiText(Res.string.run_skipped_not_paired)
    SyncRunResult.Kind.SkippedBusy -> uiText(Res.string.run_skipped_busy)
    SyncRunResult.Kind.PermissionMissing -> uiText(Res.string.run_no_permission)
    SyncRunResult.Kind.Failed -> uiText(Res.string.run_failed, detail)
}
