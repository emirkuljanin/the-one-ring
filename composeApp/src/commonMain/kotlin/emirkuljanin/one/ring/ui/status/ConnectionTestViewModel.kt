package emirkuljanin.one.ring.ui.status

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.ConnectionTestResult
import emirkuljanin.one.ring.core.data.ConnectionTester
import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.core.platform.PermissionResult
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

private const val BLUETOOTH_NOT_READY = "Bluetooth isn't ready: try again in a moment"

internal fun PermissionResult.toUiState(): ConnectionTestUiState.Done = when (this) {
    PermissionResult.Granted -> ConnectionTestUiState.Done("Bluetooth permission granted", isError = false)

    is PermissionResult.Denied -> ConnectionTestUiState.Done(
        "Bluetooth permission was denied" + if (permanently) ": allow it in the system settings" else "",
        isError = true,
    )

    PermissionResult.LocationOff ->
        ConnectionTestUiState.Done("Turn on Location: Android 11 and older need it for Bluetooth", isError = true)

    PermissionResult.BluetoothOff -> ConnectionTestUiState.Done("Turn on Bluetooth", isError = true)

    PermissionResult.BluetoothNotReady -> ConnectionTestUiState.Done(BLUETOOTH_NOT_READY, isError = true)
}

internal fun ConnectionTestResult.toUiState(): ConnectionTestUiState.Done = when (this) {
    is ConnectionTestResult.Connected ->
        ConnectionTestUiState.Done("Connected to ring $serialTail: the Bluetooth link and the Rust core work", false)

    ConnectionTestResult.Busy ->
        ConnectionTestUiState.Done("The ring is busy with another task: try again in a moment", false)

    is ConnectionTestResult.Failed -> error.toUiState(toPairedRing)
}

/**
 * Until pairing day the ring belongs to the official app (ADR 0004), so a missing bond or a dropped
 * link is the expected answer. On this phone's own paired ring they're real problems.
 */
private fun RingError.toUiState(toPairedRing: Boolean): ConnectionTestUiState.Done = when (this) {
    is RingError.Transport -> linkProblem(toPairedRing)

    is RingError.Interrupted -> if (toPairedRing) {
        ConnectionTestUiState.Done("The link dropped: put the ring on its charger and try again", true)
    } else {
        ConnectionTestUiState.Done("The link dropped: expected while the ring is paired elsewhere", false)
    }

    is RingError.NotBuiltYet -> ConnectionTestUiState.Done("Coming in a later phase: ${capability.lowercase()}", true)

    else -> ConnectionTestUiState.Done("Test failed: $message", true)
}

/** Bluetooth and link problems, each with what to do about it. */
private fun RingError.Transport.linkProblem(toPairedRing: Boolean): ConnectionTestUiState.Done = when (kind) {
    RingError.Transport.Kind.BondRequired -> if (toPairedRing) {
        ConnectionTestUiState.Done("The phone lost its bond with the ring: pair it again", true)
    } else {
        ConnectionTestUiState.Done(
            "The ring answered and asked for a bond: expected while it's paired elsewhere",
            false,
        )
    }

    RingError.Transport.Kind.NotFound ->
        ConnectionTestUiState.Done("No ring found: put it on its charger next to the phone", true)

    RingError.Transport.Kind.Timeout ->
        ConnectionTestUiState.Done("The ring didn't answer in time: put it on its charger and try again", true)

    RingError.Transport.Kind.PermissionMissing -> ConnectionTestUiState.Done("Bluetooth permission is needed", true)

    RingError.Transport.Kind.BluetoothOff -> ConnectionTestUiState.Done("Turn on Bluetooth", true)

    RingError.Transport.Kind.BluetoothNotReady -> ConnectionTestUiState.Done(BLUETOOTH_NOT_READY, true)

    RingError.Transport.Kind.LocationOff ->
        ConnectionTestUiState.Done("Turn on Location: Android 11 and older need it for Bluetooth", true)

    RingError.Transport.Kind.Gatt -> ConnectionTestUiState.Done("Bluetooth error ($message): try again", true)
}
