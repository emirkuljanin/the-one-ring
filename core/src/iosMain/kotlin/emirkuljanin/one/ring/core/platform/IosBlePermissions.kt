package emirkuljanin.one.ring.core.platform

import emirkuljanin.one.ring.core.ble.BluetoothState
import emirkuljanin.one.ring.core.ble.IosBluetooth

/**
 * [BlePermissions] on iOS. There's no permission call to make: iOS shows its dialog when the app
 * first uses Bluetooth, which is what [IosBluetooth.settledState] does. It asks only once, so any
 * "no" is permanent until the user changes it in the Settings app.
 *
 * It needs no Activity-like object, so unlike Android's it lives in `:core`.
 */
class IosBlePermissions(private val bluetooth: IosBluetooth) : BlePermissions {
    override suspend fun ensureGranted(): PermissionResult {
        if (bluetooth.isDenied) return PermissionResult.Denied(permanently = true)
        return when (bluetooth.settledState()) {
            BluetoothState.On -> PermissionResult.Granted
            BluetoothState.Unauthorized -> PermissionResult.Denied(permanently = true)
            BluetoothState.Off, BluetoothState.Unknown -> PermissionResult.BluetoothOff
        }
    }
}
