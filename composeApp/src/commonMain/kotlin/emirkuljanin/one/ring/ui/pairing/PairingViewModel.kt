package emirkuljanin.one.ring.ui.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.data.FindRingResult
import emirkuljanin.one.ring.core.data.FoundRing
import emirkuljanin.one.ring.core.data.InstallKeyResult
import emirkuljanin.one.ring.core.data.PairingRepository
import emirkuljanin.one.ring.core.data.StoredKey
import emirkuljanin.one.ring.core.data.SyncCoordinator
import emirkuljanin.one.ring.core.data.SyncTrigger
import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.core.security.KeyBackupReason
import emirkuljanin.one.ring.core.security.KeyBackupTicket
import emirkuljanin.one.ring.core.settings.PairedRingStore
import emirkuljanin.one.ring.ui.bluetooth.RING_BUSY
import emirkuljanin.one.ring.ui.bluetooth.problem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Device → "Pair ring" (docs/product.md → Pairing flow): checklist → permission → find the ring and
 * bond → confirm → install the key → back it up → done. Nothing changes on the ring before
 * [installKey], and [PairingRepository] keeps the store-first order.
 */
class PairingViewModel(
    private val repository: PairingRepository,
    private val permissions: BlePermissions,
    private val syncCoordinator: SyncCoordinator,
    private val pairedRingStore: PairedRingStore,
    private val ticket: KeyBackupTicket,
    private val demoMode: StateFlow<Boolean>,
) : ViewModel() {
    private val _state = MutableStateFlow(firstState())
    val state: StateFlow<PairingUiState> = _state.asStateFlow()

    /** The ring on the confirm step. */
    private var ring: FoundRing? = null

    init {
        // An install that finished after the user left and came back still leads to the backup step.
        viewModelScope.launch {
            ticket.pending.first { it == KeyBackupReason.JustPaired }
            _state.value = PairingUiState.BackUpKey
        }
    }

    private fun firstState(): PairingUiState = when {
        // Left the screen (or rotated) before saving a new key: that comes first.
        ticket.pending.value == KeyBackupReason.JustPaired -> PairingUiState.BackUpKey

        demoMode.value -> PairingUiState.DemoData

        else -> PairingUiState.Checklist()
    }

    fun turnOffDemo() {
        viewModelScope.launch {
            pairedRingStore.setDemoOverride(false)
            demoMode.first { !it }
            _state.value = firstState()
        }
    }

    fun tick(check: PairingCheck, on: Boolean) {
        val checklist = _state.value as? PairingUiState.Checklist ?: return
        _state.value = checklist.copy(ticked = if (on) checklist.ticked + check else checklist.ticked - check)
    }

    /** From the finished checklist. Tier 0: reads the serial, changes nothing on the ring. */
    fun findRing() {
        val checklist = _state.value as? PairingUiState.Checklist ?: return
        if (!checklist.canContinue) return
        _state.value = PairingUiState.Working("Looking for your ring. Accept the pairing request if the phone asks")
        viewModelScope.launch {
            _state.value = when (val problem = permissions.ensureGranted().problem()) {
                null -> repository.findRing().toState(checklist)
                else -> checklist.copy(problem = problem)
            }
        }
    }

    private fun FindRingResult.toState(checklist: PairingUiState.Checklist): PairingUiState = when (this) {
        is FindRingResult.Found -> confirm(ring)
        is FindRingResult.Failed -> checklist.copy(problem = findProblem(error))
        FindRingResult.Busy -> checklist.copy(problem = RING_BUSY)
        FindRingResult.Demo -> PairingUiState.DemoData
    }

    private fun confirm(found: FoundRing): PairingUiState {
        ring = found
        return when (found.storedKey) {
            StoredKey.Unreadable -> PairingUiState.Failed(KEY_UNREADABLE)
            else -> PairingUiState.Confirm(found.serialTail, reusesKey = found.storedKey == StoredKey.Present)
        }
    }

    /** From the confirm step only. **Tier: changes the ring's key** (pairing day, owner present). */
    fun installKey() {
        val target = ring.takeIf { _state.value is PairingUiState.Confirm } ?: return
        _state.value = PairingUiState.Working("Installing the key. Keep the ring on its charger")
        viewModelScope.launch {
            _state.value = when (val result = repository.installKey(target)) {
                is InstallKeyResult.Paired -> PairingUiState.BackUpKey

                is InstallKeyResult.Failed ->
                    PairingUiState.Failed(installProblem(result.error, result.keySaved), canTrySync = result.keySaved)

                InstallKeyResult.DifferentRing ->
                    PairingUiState.Failed("A different ring answered this time. Nothing was sent to it.")

                InstallKeyResult.KeyUnreadable -> PairingUiState.Failed(KEY_UNREADABLE)

                InstallKeyResult.Busy -> PairingUiState.Failed(RING_BUSY)

                InstallKeyResult.Demo -> PairingUiState.DemoData
            }
        }
    }

    /** Back to the checklist, still ticked: the next try finds the ring again and asks again. */
    fun retry() {
        ring = null
        _state.value = PairingUiState.Checklist(ticked = PairingCheck.entries.toSet())
    }

    fun keySaved() {
        ticket.clear()
        _state.value = PairingUiState.Done
    }

    /** The sync belongs to the app, not to this screen: it continues on the Device tab. */
    fun syncNow() {
        viewModelScope.launch { syncCoordinator.syncNow(SyncTrigger.Manual) }
    }

    private companion object {
        const val KEY_UNREADABLE =
            "This phone has a key for this ring that it can't read. Import the key from your backup first."
    }
}
