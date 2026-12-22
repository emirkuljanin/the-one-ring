package emirkuljanin.one.ring.ui.device

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.SyncCoordinator
import emirkuljanin.one.ring.core.data.SyncOutcome
import emirkuljanin.one.ring.core.data.SyncState
import emirkuljanin.one.ring.core.data.SyncTrigger
import emirkuljanin.one.ring.core.security.redactSerial
import emirkuljanin.one.ring.core.settings.PairedRingStore
import emirkuljanin.one.ring.ui.bluetooth.RING_BUSY
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Device tab. Phase 2 builds its Sync section on the shared [SyncCoordinator].
 *
 * @param ticks recomputes the state, so "3 h ago" stays true while the screen is open. Once a
 *   minute in the app, and only while the screen observes [state]; tests drive it by hand.
 */
@OptIn(ExperimentalTime::class)
class DeviceViewModel(
    private val syncCoordinator: SyncCoordinator,
    private val demoMode: StateFlow<Boolean?>,
    private val pairedRingStore: PairedRingStore,
    private val clock: Clock,
    private val timeZone: TimeZone,
    ticks: Flow<Unit> = everyMinute(),
) : ViewModel() {
    // A tap that started nothing (the link was busy) says so for a few seconds. It clears early
    // when another sync starts, so it never sits next to a newer result.
    private val notice = MutableStateFlow<String?>(null)
    private var noticeJob: Job? = null

    private val ringCard: Flow<RingCard> = combine(
        pairedRingStore.pairedRing,
        pairedRingStore.keyNeedsBackup,
    ) { ring, needsBackup ->
        RingCard(ring?.let { redactSerial(it.serial) }, needsBackup = needsBackup && ring != null)
    }

    val state: StateFlow<DeviceUiState> = combine(
        syncCoordinator.state,
        notice,
        demoMode,
        ringCard,
        ticks,
    ) { sync, notice, demo, ring, _ ->
        toUiState(sync, demo == true, ring, notice)
    }
        // WhileSubscribed: the minute ticker runs only while the screen observes the state.
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            toUiState(syncCoordinator.state.value, demoMode.value == true, RingCard()),
        )

    /** The button and pull-to-refresh. A pull during a sync joins it (SyncCoordinator). */
    fun syncNow() {
        clearNotice()
        viewModelScope.launch {
            val outcome = syncCoordinator.syncNow(SyncTrigger.Manual)
            if (outcome == SyncOutcome.Skipped(SyncOutcome.SkipReason.Busy)) showNotice(outcomeMessage(outcome))
        }
    }

    /** The "Demo data" switch. Off means the real ring, even before one is paired. */
    fun setDemo(on: Boolean) {
        viewModelScope.launch {
            try {
                pairedRingStore.setDemoOverride(on)
            } catch (_: RingError) {
                showNotice("Couldn't save the demo data setting: try again")
            }
        }
    }

    private fun showNotice(message: String) {
        clearNotice()
        notice.value = message
        noticeJob = viewModelScope.launch {
            withTimeoutOrNull(NOTICE_SHOWN_FOR) { syncCoordinator.state.first { it.isSyncing } }
            notice.value = null
        }
    }

    private fun clearNotice() {
        noticeJob?.cancel()
        notice.value = null
    }

    private fun toUiState(sync: SyncState, demo: Boolean, ring: RingCard, notice: String? = null) = DeviceUiState(
        isDemo = demo,
        ring = ring,
        sync = SyncCard(
            isSyncing = sync.isSyncing,
            progress = sync.stage?.let { stage ->
                if (sync.eventsSynced > 0) "${stage.label} · ${sync.eventsSynced} events" else stage.label
            },
            lastSync = sync.lastSyncAt?.let { lastSyncLabel(it, clock.now(), timeZone) } ?: "Never",
            result = sync.lastOutcome?.let(::outcomeMessage),
            resultIsError = sync.lastOutcome is SyncOutcome.Failed || sync.lastOutcome is SyncOutcome.PermissionMissing,
            notice = notice.takeUnless { sync.isSyncing },
        ),
    )
}

/** Emits now and then once a minute, for labels that show an age. */
private fun everyMinute(): Flow<Unit> = flow {
    while (true) {
        emit(Unit)
        delay(1.minutes)
    }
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
private const val STOP_TIMEOUT_MS = 5_000L
private val NOTICE_SHOWN_FOR = 4.seconds

/** The last run's outcome in words (docs/product.md → Sync). Never includes the key. */
internal fun outcomeMessage(outcome: SyncOutcome): String = when (outcome) {
    is SyncOutcome.Success -> "Synced ${outcome.eventsSynced} events"

    is SyncOutcome.Skipped -> when (outcome.reason) {
        SyncOutcome.SkipReason.NotPaired -> "No ring paired yet"
        SyncOutcome.SkipReason.Demo -> "Background sync is off with demo data"
        SyncOutcome.SkipReason.Busy -> RING_BUSY
    }

    SyncOutcome.PermissionMissing -> "Bluetooth permission is needed to sync"

    is SyncOutcome.Failed -> when (val error = outcome.error) {
        is RingError.NotBuiltYet -> "Coming in a later phase: ${error.capability.lowercase()}"
        is RingError.NotPaired -> "No key for this ring: import it from your backup"
        else -> "Sync failed: ${error.message}" + if (outcome.retryable) " (try again)" else ""
    }
}
