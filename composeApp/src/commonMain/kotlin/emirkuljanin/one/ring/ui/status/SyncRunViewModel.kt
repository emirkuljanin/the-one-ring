package emirkuljanin.one.ring.ui.status

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.settings.SyncRecord
import emirkuljanin.one.ring.core.settings.SyncStatusStore
import emirkuljanin.one.ring.ui.components.everyMinute
import emirkuljanin.one.ring.ui.components.lastSyncLabel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Diagnostics → "Last sync run". The only place that shows what an unattended sync did. */
@OptIn(ExperimentalTime::class)
class SyncRunViewModel(
    statusStore: SyncStatusStore,
    private val clock: Clock,
    private val timeZone: TimeZone,
) : ViewModel() {
    val state: StateFlow<SyncRunUiState> =
        combine(statusStore.last, everyMinute()) { record, _ -> record.toUiState() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SyncRunUiState.Loading)

    private fun SyncRecord?.toUiState(): SyncRunUiState = when (this) {
        null -> SyncRunUiState.Empty
        else -> SyncRunUiState.Content("$trigger · ${lastSyncLabel(at, clock.now(), timeZone)}", outcome)
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
