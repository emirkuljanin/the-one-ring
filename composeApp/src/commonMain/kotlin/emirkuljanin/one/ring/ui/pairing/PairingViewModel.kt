package emirkuljanin.one.ring.ui.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.data.FindRingResult
import emirkuljanin.one.ring.core.data.FoundRing
import emirkuljanin.one.ring.core.data.InstallKeyResult
import emirkuljanin.one.ring.core.data.Installation
import emirkuljanin.one.ring.core.data.KeyBackupResult
import emirkuljanin.one.ring.core.data.PairingRepository
import emirkuljanin.one.ring.core.data.SyncCoordinator
import emirkuljanin.one.ring.core.data.SyncTrigger
import emirkuljanin.one.ring.core.demo.awaitKnown
import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.core.settings.PairedRingStore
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
 *
 * It never sees the key. A key without a backup comes first, whatever happened since it was made.
 */
class PairingViewModel(
    private val repository: PairingRepository,
    private val permissions: BlePermissions,
    private val syncCoordinator: SyncCoordinator,
    private val pairedRingStore: PairedRingStore,
    private val demoMode: StateFlow<Boolean?>,
) : ViewModel() {
    private val _state = MutableStateFlow<PairingUiState>(PairingUiState.Starting)
    val state: StateFlow<PairingUiState> = _state.asStateFlow()

    /** The ring on the confirm step. */
    private var ring: FoundRing? = null

    init {
        viewModelScope.launch {
            if (repository.installation.value == null) _state.value = firstState()
            // An install outlives this screen: one that was started earlier shows its progress and result here.
            repository.installation.collect { installation ->
                when (installation) {
                    null -> Unit
                    Installation.Running -> _state.value = PairingUiState.Working(INSTALLING)
                    is Installation.Ended -> showEnd(installation.result)
                }
            }
        }
    }

    private suspend fun showEnd(result: InstallKeyResult) {
        _state.value = if (result == InstallKeyResult.Paired) backUpKey() else result.toProblem()
        repository.installationSeen()
    }

    private suspend fun firstState(): PairingUiState = when {
        repository.needsBackup.first() -> backUpKey()
        demoMode.awaitKnown() -> PairingUiState.DemoData
        else -> PairingUiState.Checklist()
    }

    private suspend fun backUpKey(): PairingUiState = when (repository.offerBackup()) {
        KeyBackupResult.Ready -> PairingUiState.BackUpKey
        else -> PairingUiState.Failed(KEY_NOT_SHOWN)
    }

    fun turnOffDemo() {
        viewModelScope.launch {
            pairedRingStore.setDemoOverride(false)
            demoMode.first { it == false }
            _state.value = PairingUiState.Checklist()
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
                null -> repository.findRing().also { ring = (it as? FindRingResult.Found)?.ring }.toState(checklist)
                else -> checklist.copy(problem = problem)
            }
        }
    }

    /** From the confirm step only. **Tier: changes the ring's key** (pairing day, owner present). */
    fun installKey() {
        val target = ring.takeIf { _state.value is PairingUiState.Confirm } ?: return
        _state.value = PairingUiState.Working(INSTALLING)
        // Its own answer, not only [PairingRepository.installation]: another open screen may have seen that one.
        viewModelScope.launch { showEnd(repository.installKey(target)) }
    }

    /** Back to the checklist, still ticked: the next try finds the ring again and asks again. */
    fun retry() {
        ring = null
        _state.value = PairingUiState.Checklist(ticked = PairingCheck.entries.toSet())
    }

    fun keySaved() {
        viewModelScope.launch {
            repository.confirmBackup()
            _state.value = PairingUiState.Done
        }
    }

    /** The sync belongs to the app, not to this screen: it continues on the Device tab. */
    fun syncNow() {
        viewModelScope.launch { syncCoordinator.syncNow(SyncTrigger.Manual) }
    }

    private companion object {
        const val INSTALLING = "Installing the key. Keep the ring on its charger"
        const val KEY_NOT_SHOWN =
            "The ring's key is saved on this phone but can't be shown right now. Back it up later: Device → Ring key."
    }
}
