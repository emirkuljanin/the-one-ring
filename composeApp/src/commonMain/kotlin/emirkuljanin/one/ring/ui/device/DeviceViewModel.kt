package emirkuljanin.one.ring.ui.device

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.SyncCoordinator
import emirkuljanin.one.ring.core.data.SyncOutcome
import emirkuljanin.one.ring.core.data.SyncState
import emirkuljanin.one.ring.core.security.redactSerial
import emirkuljanin.one.ring.core.settings.PairedRingStore
import emirkuljanin.one.ring.core.settings.SyncTrigger
import emirkuljanin.one.ring.ui.bluetooth.KEY_REJECTED
import emirkuljanin.one.ring.ui.bluetooth.NO_RING_KEY
import emirkuljanin.one.ring.ui.bluetooth.RING_BUSY
import emirkuljanin.one.ring.ui.components.everyMinute
import emirkuljanin.one.ring.ui.components.lastSyncLabel
import emirkuljanin.one.ring.ui.components.whileOnScreen
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.device_demo_not_saved
import emirkuljanin.one.ring.ui.resources.device_never_synced
import emirkuljanin.one.ring.ui.resources.sync_progress
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime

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
    private val notice = MutableStateFlow<UiText?>(null)
    private var noticeJob: Job? = null

    private val ringCard: Flow<RingCard> = pairedRingStore.settings.map { settings ->
        RingCard(settings.ring?.let { redactSerial(it.serial) }, needsBackup = settings.keyNeedsBackup)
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
            whileOnScreen,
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
                showNotice(uiText(Res.string.device_demo_not_saved))
            }
        }
    }

    private fun showNotice(message: UiText) {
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

    private fun toUiState(sync: SyncState, demo: Boolean, ring: RingCard, notice: UiText? = null) = DeviceUiState(
        isDemo = demo,
        ring = ring,
        sync = SyncCard(
            isSyncing = sync.isSyncing,
            progress = sync.stage?.let { stage ->
                val label = stage.label()
                if (sync.eventsSynced > 0) uiText(Res.string.sync_progress, label, sync.eventsSynced) else label
            },
            lastSync =
            sync.lastSyncAt?.let { lastSyncLabel(it, clock.now(), timeZone) }
                ?: uiText(Res.string.device_never_synced),
            result = sync.lastOutcome?.let(::outcomeMessage),
            resultIsError = sync.lastOutcome is SyncOutcome.Failed || sync.lastOutcome is SyncOutcome.PermissionMissing,
            notice = notice.takeUnless { sync.isSyncing },
        ),
    )
}

private val NOTICE_SHOWN_FOR = 4.seconds
