package emirkuljanin.one.ring.ui.status

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.platform.platformName
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Phase 1 proof that Kotlin reaches Rust: it asks the core for its version.
 *
 * This is the template every screen follows (compose-ui skill):
 * - a shared ViewModel (from JetBrains' multiplatform lifecycle library)
 * - one `StateFlow<UiState>`
 * - work done in `viewModelScope`
 * - dependencies are interfaces from `:core` only
 */
class CoreStatusViewModel(private val ringCore: RingCore) : ViewModel() {
    private val _state = MutableStateFlow<CoreStatusUiState>(CoreStatusUiState.Loading)
    val state: StateFlow<CoreStatusUiState> = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        _state.value = CoreStatusUiState.Loading
        viewModelScope.launch {
            _state.value = runCatching { ringCore.coreVersion() }.fold(
                onSuccess = { CoreStatusUiState.Content(coreVersion = it, platform = platformName()) },
                onFailure = { CoreStatusUiState.Error(it.message ?: it::class.simpleName.orEmpty()) },
            )
        }
    }
}
