package emirkuljanin.one.ring.ui.key

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.KeyBackupResult
import emirkuljanin.one.ring.core.data.PairingRepository
import emirkuljanin.one.ring.core.security.KeyBackupTicket
import emirkuljanin.one.ring.core.security.KeyOffer
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.key_none
import emirkuljanin.one.ring.ui.resources.key_storage_silent
import emirkuljanin.one.ring.ui.resources.key_unreadable
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.uiText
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

                KeyBackupResult.NoKey, null -> KeyBackupUiState.Ask(problem = uiText(Res.string.key_none))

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

internal val STORAGE_SILENT = uiText(Res.string.key_storage_silent)

/** Why the saved key can't be shown. */
private fun keyReadProblem(error: RingError): UiText = when (error) {
    is RingError.Internal -> STORAGE_SILENT
    else -> uiText(Res.string.key_unreadable)
}
