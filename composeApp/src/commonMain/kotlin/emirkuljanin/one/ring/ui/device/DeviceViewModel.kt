package emirkuljanin.one.ring.ui.device

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.SyncCoordinator
import emirkuljanin.one.ring.core.data.SyncOutcome
import emirkuljanin.one.ring.core.data.SyncState
import emirkuljanin.one.ring.core.data.SyncTrigger
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Device tab. Phase 2 builds its Sync section on the shared [SyncCoordinator]. */
@OptIn(ExperimentalTime::class)
class DeviceViewModel(
    private val syncCoordinator: SyncCoordinator,
    private val isDemo: Boolean,
    private val clock: Clock,
    private val timeZone: TimeZone,
) : ViewModel() {
    val state: StateFlow<DeviceUiState> = syncCoordinator.state
        .map { toUiState(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, toUiState(syncCoordinator.state.value))

    /** The button and pull-to-refresh. A pull during a sync joins it (SyncCoordinator). */
    fun syncNow() {
        viewModelScope.launch { syncCoordinator.syncNow(SyncTrigger.Manual) }
    }

    private fun toUiState(sync: SyncState) = DeviceUiState(
        isDemo = isDemo,
        sync = SyncCard(
            isSyncing = sync.isSyncing,
            progress = sync.stage?.let { stage ->
                if (sync.eventsSynced > 0) "${stage.label} · ${sync.eventsSynced} events" else stage.label
            },
            lastSync = sync.lastSyncAt?.let { lastSyncLabel(it, clock.now(), timeZone) } ?: "Never",
            result = sync.lastOutcome?.let(::outcomeMessage),
            resultIsError = sync.lastOutcome is SyncOutcome.Failed || sync.lastOutcome is SyncOutcome.PermissionMissing,
        ),
    )
}

/** "06:00 · 3 h ago": the local time of the last sync and its age. */
@OptIn(ExperimentalTime::class)
internal fun lastSyncLabel(at: Instant, now: Instant, timeZone: TimeZone): String {
    val local = at.toLocalDateTime(timeZone)
    val time = "${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}"
    return "$time · ${ageLabel(now - at)}"
}

private fun ageLabel(age: Duration): String = when {
    age.inWholeMinutes < 1 -> "just now"
    age.inWholeHours < 1 -> "${age.inWholeMinutes} min ago"
    age.inWholeHours < HOURS_SHOWN_AS_HOURS -> "${age.inWholeHours} h ago"
    else -> "${age.inWholeDays} days ago"
}

private const val HOURS_SHOWN_AS_HOURS = 48

/** The last run's outcome in words (docs/product.md → Sync). Never includes the key. */
internal fun outcomeMessage(outcome: SyncOutcome): String = when (outcome) {
    is SyncOutcome.Success -> "Synced ${outcome.eventsSynced} events"

    is SyncOutcome.Skipped -> when (outcome.reason) {
        SyncOutcome.SkipReason.NotPaired -> "No ring paired yet"
        SyncOutcome.SkipReason.Demo -> "Background sync is off with demo data"
        SyncOutcome.SkipReason.Busy -> "A sync is already running"
    }

    SyncOutcome.PermissionMissing -> "Bluetooth permission is needed to sync"

    is SyncOutcome.Failed -> when (val error = outcome.error) {
        is RingError.NotBuiltYet -> "Coming in a later phase: ${error.capability.lowercase()}"
        is RingError.NotPaired -> "No key for this ring: import it from your backup"
        else -> "Sync failed: ${error.message}" + if (outcome.retryable) " (try again)" else ""
    }
}
