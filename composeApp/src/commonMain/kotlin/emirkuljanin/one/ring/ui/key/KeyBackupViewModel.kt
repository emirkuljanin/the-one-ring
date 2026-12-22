package emirkuljanin.one.ring.ui.key

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.KeyBackupResult
import emirkuljanin.one.ring.core.data.PairingRepository
import emirkuljanin.one.ring.core.security.KeyBackupReason
import emirkuljanin.one.ring.core.security.KeyBackupTicket
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Shows the ring's key again, behind a confirm step (ring-safety skill → Key lifecycle). */
class KeyBackupViewModel(
    private val repository: PairingRepository,
    private val ticket: KeyBackupTicket,
) : ViewModel() {
    private val _state = MutableStateFlow(
        // A key that still needs its first backup goes straight to the key.
        if (ticket.pending.value == null) KeyBackupUiState.Ask() else KeyBackupUiState.Showing,
    )
    val state: StateFlow<KeyBackupUiState> = _state.asStateFlow()

    fun show() {
        _state.value = KeyBackupUiState.Ask(isLoading = true)
        viewModelScope.launch {
            _state.value = when (val result = repository.offerBackup()) {
                KeyBackupResult.Ready -> KeyBackupUiState.Showing
                KeyBackupResult.NoKey -> KeyBackupUiState.Ask(problem = "This phone has no ring key yet")
                is KeyBackupResult.Failed -> KeyBackupUiState.Ask(problem = readProblem(result.error))
            }
        }
    }

    fun saved() {
        ticket.clear()
        _state.value = KeyBackupUiState.Saved
    }

    /**
     * Leaving withdraws a key that was only shown again, so coming back asks first. A new key stays
     * until it's saved.
     */
    fun hide() {
        if (ticket.pending.value != KeyBackupReason.OnRequest) return
        ticket.clear()
        _state.value = KeyBackupUiState.Ask()
    }

    override fun onCleared() = hide()

    private fun readProblem(error: RingError): String = when (error) {
        is RingError.Interrupted -> "The phone's key storage didn't respond: try again"
        else -> "The key on this phone can't be read: import it from your backup"
    }
}
