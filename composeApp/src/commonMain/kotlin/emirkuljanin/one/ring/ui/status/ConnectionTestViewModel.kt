package emirkuljanin.one.ring.ui.status

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.ConnectionTestResult
import emirkuljanin.one.ring.core.data.ConnectionTester
import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.ui.bluetooth.LINK_DROPPED
import emirkuljanin.one.ring.ui.bluetooth.LOST_BOND
import emirkuljanin.one.ring.ui.bluetooth.RING_BUSY
import emirkuljanin.one.ring.ui.bluetooth.advice
import emirkuljanin.one.ring.ui.bluetooth.problem
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.error_not_built
import emirkuljanin.one.ring.ui.resources.test_connected
import emirkuljanin.one.ring.ui.resources.test_dropped
import emirkuljanin.one.ring.ui.resources.test_failed
import emirkuljanin.one.ring.ui.resources.test_granted
import emirkuljanin.one.ring.ui.resources.test_wants_bond
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Diagnostics → "Test connection": asks for the Bluetooth permission, then runs the tier-0 test
 * (connect, read the serial, disconnect). Nothing changes on the ring.
 */
class ConnectionTestViewModel(
    private val permissions: BlePermissions,
    private val tester: ConnectionTester,
) : ViewModel() {
    private val _state = MutableStateFlow<ConnectionTestUiState>(ConnectionTestUiState.Idle)
    val state: StateFlow<ConnectionTestUiState> = _state.asStateFlow()

    fun run() {
        if (_state.value == ConnectionTestUiState.Running) return
        _state.value = ConnectionTestUiState.Running
        viewModelScope.launch {
            _state.value = when (val permission = permissions.ensureGranted()) {
                PermissionResult.Granted -> tester.run().toUiState()
                else -> permission.toUiState()
            }
        }
    }
}

internal fun PermissionResult.toUiState(): ConnectionTestUiState.Done = when (val problem = problem()) {
    null -> ConnectionTestUiState.Done(uiText(Res.string.test_granted), isError = false)
    else -> ConnectionTestUiState.Done(problem, isError = true)
}

internal fun ConnectionTestResult.toUiState(): ConnectionTestUiState.Done = when (this) {
    is ConnectionTestResult.Connected ->
        ConnectionTestUiState.Done(uiText(Res.string.test_connected, serialTail), false)

    ConnectionTestResult.Busy ->
        ConnectionTestUiState.Done(RING_BUSY, false)

    is ConnectionTestResult.Failed -> error.toUiState(toPairedRing)
}

/**
 * Until pairing day the ring belongs to the official app (ADR 0004), so a missing bond or a dropped
 * link is the expected answer. On this phone's own paired ring they're real problems.
 */
private fun RingError.toUiState(toPairedRing: Boolean): ConnectionTestUiState.Done = when (this) {
    is RingError.Transport -> linkProblem(toPairedRing)

    is RingError.Interrupted -> if (toPairedRing) {
        ConnectionTestUiState.Done(LINK_DROPPED, true)
    } else {
        ConnectionTestUiState.Done(uiText(Res.string.test_dropped), false)
    }

    is RingError.NotBuiltYet -> ConnectionTestUiState.Done(uiText(Res.string.error_not_built), true)

    else -> ConnectionTestUiState.Done(uiText(Res.string.test_failed, message.orEmpty()), true)
}

private fun RingError.Transport.linkProblem(toPairedRing: Boolean): ConnectionTestUiState.Done = when {
    kind != RingError.Transport.Kind.BondRequired -> ConnectionTestUiState.Done(advice(), true)

    toPairedRing -> ConnectionTestUiState.Done(LOST_BOND, true)

    else -> ConnectionTestUiState.Done(
        uiText(Res.string.test_wants_bond),
        false,
    )
}
