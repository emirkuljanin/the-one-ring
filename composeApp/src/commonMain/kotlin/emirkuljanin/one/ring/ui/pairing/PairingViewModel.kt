package emirkuljanin.one.ring.ui.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.FindRingResult
import emirkuljanin.one.ring.core.data.FoundRing
import emirkuljanin.one.ring.core.data.InstallKeyResult
import emirkuljanin.one.ring.core.data.Installation
import emirkuljanin.one.ring.core.data.KeyBackupResult
import emirkuljanin.one.ring.core.data.PairingRepository
import emirkuljanin.one.ring.core.data.StoredKey
import emirkuljanin.one.ring.core.data.SyncCoordinator
import emirkuljanin.one.ring.core.demo.awaitKnown
import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.core.security.KeyBackupTicket
import emirkuljanin.one.ring.core.security.KeyOffer
import emirkuljanin.one.ring.core.settings.PairedRingStore
import emirkuljanin.one.ring.core.settings.SyncTrigger
import emirkuljanin.one.ring.ui.bluetooth.problem
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.pairing_finding
import emirkuljanin.one.ring.ui.resources.pairing_installing
import emirkuljanin.one.ring.ui.resources.pairing_reading_key
import emirkuljanin.one.ring.ui.resources.pairing_setting_not_saved
import emirkuljanin.one.ring.ui.text.uiText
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
    private val ticket: KeyBackupTicket,
    private val demoMode: StateFlow<Boolean?>,
) : ViewModel() {
    private val _state = MutableStateFlow<PairingUiState>(PairingUiState.Starting)
    val state: StateFlow<PairingUiState> = _state.asStateFlow()

    /** The ring on the confirm step. */
    private var ring: FoundRing? = null
    private var ticked: Set<PairingCheck> = emptySet()
    private var offer: KeyOffer? = null

    init {
        // The factory, not a bare lambda: only the JVM's AutoCloseable converts from one, so iOS wouldn't compile.
        addCloseable(AutoCloseable { offer?.let(ticket::withdraw) })
        viewModelScope.launch {
            if (repository.installation.value == null) _state.value = backup() ?: demoMode.firstStep()
            // An install outlives this screen: one that was started earlier shows its progress and result here.
            repository.installation.collect { installation ->
                when (installation) {
                    // Another open pairing screen already showed how the install ended.
                    null -> if (_state.value == PairingUiState.Working(INSTALLING)) {
                        _state.value = backup() ?: demoMode.firstStep()
                    }

                    Installation.Running -> _state.value = PairingUiState.Working(INSTALLING)

                    is Installation.Ended -> showEnd(installation.result)
                }
            }
        }
    }

    private suspend fun showEnd(result: InstallKeyResult) {
        _state.value = if (result == InstallKeyResult.Paired) backup() ?: PairingUiState.Done else result.toProblem()
        repository.installationSeen()
    }

    /** Null when no backup is due: a key that is backed up is only shown when the user asks (Device screen). */
    private suspend fun backup(): PairingUiState? {
        val result = repository.offerBackup(onlyIfDue = true) ?: return null
        if (result is KeyBackupResult.Ready) offer = result.offer
        return result.toState()
    }

    fun turnOffDemo() {
        viewModelScope.launch {
            _state.value = try {
                pairedRingStore.setDemoOverride(false)
                demoMode.first { it == false }
                PairingUiState.Checklist()
            } catch (_: RingError) {
                PairingUiState.DemoData(uiText(Res.string.pairing_setting_not_saved))
            }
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
        ticked = checklist.ticked
        _state.value = PairingUiState.Working(uiText(Res.string.pairing_finding))
        viewModelScope.launch {
            _state.value = when (val problem = permissions.ensureGranted().problem()) {
                null -> repository.findRing().also { ring = (it as? FindRingResult.Found)?.ring }.toState(checklist)
                else -> checklist.copy(problem = problem)
            }
        }
    }

    /** The first of two yeses: only asks. The key is still there until [installKey]. */
    fun replaceKey() {
        val current = _state.value as? PairingUiState.KeyUnreadable ?: return
        _state.value = PairingUiState.Confirm(current.serialTail, StoredKey.Unreadable)
    }

    /** From the confirm step only. **Tier: changes the ring's key** (pairing day, owner present). */
    fun installKey() {
        val confirmed = _state.value as? PairingUiState.Confirm ?: return
        val target = ring ?: return
        val replaces = confirmed.storedKey == StoredKey.Unreadable
        _state.value = PairingUiState.Working(INSTALLING)
        // Its own answer, not only [PairingRepository.installation]: another open screen may have seen that one.
        viewModelScope.launch { showEnd(repository.installKey(target, replaceUnreadable = replaces)) }
    }

    /** Reads the key again, or goes back to the checklist as it was: the next try finds the ring and asks again. */
    fun retry() {
        val current = _state.value
        if (current is PairingUiState.KeyNotShown && current.canRetry) {
            _state.value = PairingUiState.Working(uiText(Res.string.pairing_reading_key))
            viewModelScope.launch { _state.value = backup() ?: demoMode.firstStep() }
        } else if (current is PairingUiState.KeyNotShown || current is PairingUiState.Failed) {
            ring = null
            _state.value = PairingUiState.Checklist(ticked)
        }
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
        val INSTALLING = uiText(Res.string.pairing_installing)
    }
}

private suspend fun StateFlow<Boolean?>.firstStep(): PairingUiState =
    if (awaitKnown()) PairingUiState.DemoData() else PairingUiState.Checklist()
