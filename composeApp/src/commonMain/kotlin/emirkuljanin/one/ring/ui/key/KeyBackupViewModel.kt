package emirkuljanin.one.ring.ui.key

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.KeyBackupResult
import emirkuljanin.one.ring.core.data.PairingRepository
import emirkuljanin.one.ring.core.security.KeyBackupTicket
import emirkuljanin.one.ring.core.security.KeyOffer
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Shows the ring's key, always behind a confirm step (ring-safety skill → Key lifecycle). */
class KeyBackupViewModel(
    private val repository: PairingRepository,
    private val ticket: KeyBackupTicket,
) : ViewModel() {
    private val _state = MutableStateFlow<KeyBackupUiState>(KeyBackupUiState.Ask())
    val state: StateFlow<KeyBackupUiState> = _state.asStateFlow()
    private var loading: Job? = null
    private var offer: KeyOffer? = null

    fun show() {
        _state.value = KeyBackupUiState.Ask(isLoading = true)
        loading = viewModelScope.launch {
            _state.value = when (val result = repository.offerBackup()) {
                is KeyBackupResult.Ready -> {
                    offer = result.offer
                    KeyBackupUiState.Showing
                }

                KeyBackupResult.NoKey, null -> KeyBackupUiState.Ask(problem = "This phone has no ring key yet")

                is KeyBackupResult.Failed -> KeyBackupUiState.Ask(problem = keyReadProblem(result.error))
            }
        }
    }

    fun saved() {
        viewModelScope.launch {
            repository.confirmBackup()
            _state.value = KeyBackupUiState.Saved
        }
    }

    /** Leaving hides the key, also one that is still loading, so coming back asks first. */
    fun hide() {
        loading?.cancel()
        offer?.let(ticket::withdraw)
        if (_state.value != KeyBackupUiState.Saved) _state.value = KeyBackupUiState.Ask()
    }
}

internal const val STORAGE_SILENT = "This phone's storage didn't respond: try again"

/** Why the saved key can't be shown. */
private fun keyReadProblem(error: RingError): String = when (error) {
    is RingError.Internal -> STORAGE_SILENT
    else -> "This phone can't read the key any more: import it if you saved it"
}
