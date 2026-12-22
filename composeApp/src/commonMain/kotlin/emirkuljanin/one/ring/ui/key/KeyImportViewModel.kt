package emirkuljanin.one.ring.ui.key

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.data.FindRingResult
import emirkuljanin.one.ring.core.data.FoundRing
import emirkuljanin.one.ring.core.data.ImportKeyResult
import emirkuljanin.one.ring.core.data.PairingRepository
import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.ui.bluetooth.RING_BUSY
import emirkuljanin.one.ring.ui.bluetooth.connectProblem
import emirkuljanin.one.ring.ui.bluetooth.problem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Imports a backed-up key: after a reinstall, or on the second phone. A phone that isn't linked to a
 * ring yet first connects to read its serial (tier 0), because keys are stored per ring.
 */
class KeyImportViewModel(
    private val repository: PairingRepository,
    private val permissions: BlePermissions,
) : ViewModel() {
    private val _state = MutableStateFlow<KeyImportUiState>(KeyImportUiState.Form())
    val state: StateFlow<KeyImportUiState> = _state.asStateFlow()

    /** Kept so the "replace?" answer doesn't connect again. */
    private var ring: FoundRing? = null

    /** [typedKey] is passed straight on and not kept. */
    fun import(typedKey: String, replace: Boolean = false) {
        if (_state.value is KeyImportUiState.Working) return
        _state.value = KeyImportUiState.Working("Checking the key")
        viewModelScope.launch {
            val valid = repository.isValidKey(typedKey)
            if (valid != true) {
                _state.value = KeyImportUiState.Form(if (valid == null) CHECK_FAILED else INVALID_KEY)
                return@launch
            }
            val target = ring ?: repository.linkedRing() ?: findRing() ?: return@launch
            ring = target
            _state.value = when (val result = repository.importKey(target, typedKey, replace)) {
                is ImportKeyResult.Imported -> KeyImportUiState.Done(result.serialTail)
                ImportKeyResult.InvalidKey -> KeyImportUiState.Form(INVALID_KEY)
                ImportKeyResult.NeedsReplace -> KeyImportUiState.Form(askReplace = true)
                ImportKeyResult.Busy -> KeyImportUiState.Form(RING_BUSY)
                is ImportKeyResult.Failed -> KeyImportUiState.Form("Couldn't save the key on this phone: try again")
            }
        }
    }

    /** Null after putting the reason on screen. */
    private suspend fun findRing(): FoundRing? {
        val problem = permissions.ensureGranted().problem()
        if (problem != null) {
            _state.value = KeyImportUiState.Form(problem)
            return null
        }
        _state.value = KeyImportUiState.Working("Looking for your ring")
        val reason = when (val result = repository.findRing()) {
            is FindRingResult.Found -> return result.ring
            FindRingResult.Busy -> RING_BUSY
            FindRingResult.Demo -> "Turn off demo data first"
            is FindRingResult.Failed -> connectProblem(result.error)
        }
        _state.value = KeyImportUiState.Form(reason)
        return null
    }

    private companion object {
        const val INVALID_KEY = "That isn't a ring key: it has 32 characters, 0–9 and a–f"
        const val CHECK_FAILED = "Something went wrong on this phone: try again"
    }
}
