package emirkuljanin.one.ring.ui.measurements

import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.ui.bluetooth.problem
import emirkuljanin.one.ring.ui.text.UiText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * How the last switch of one ring setting went. A second tap while the ring is being asked does nothing, and nothing
 * is sent without the Bluetooth permission.
 */
internal class SwitchRun(
    private val scope: CoroutineScope,
    private val permissions: BlePermissions,
) {
    /** @param on what the ring was told, or null before the first time */
    data class State(
        val on: Boolean? = null,
        val isSwitching: Boolean = false,
        val problem: UiText? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** @param switch tells the ring, and returns what went wrong */
    fun start(on: Boolean, switch: suspend () -> UiText?) {
        if (_state.value.isSwitching) return
        _state.value = State(on, isSwitching = true)
        scope.launch {
            val problem = when (val permission = permissions.ensureGranted()) {
                PermissionResult.Granted -> switch()
                else -> permission.problem()
            }
            _state.value = State(on, problem = problem)
        }
    }
}
