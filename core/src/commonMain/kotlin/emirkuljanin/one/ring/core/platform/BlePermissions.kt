package emirkuljanin.one.ring.core.platform

/**
 * Asks for what BLE needs (ble-transport skill → Permissions). Activity-bound on Android, so it's
 * implemented in `:androidApp` (`AndroidBlePermissions`); the API-level branch lives only there. iOS
 * needs no such object: `IosBlePermissions` is in `:core`.
 * ViewModels call it before anything that connects; the transport itself only checks.
 */
interface BlePermissions {
    suspend fun ensureGranted(): PermissionResult
}

sealed interface PermissionResult {
    data object Granted : PermissionResult

    /** [permanently]: "don't ask again" was chosen, so only the system settings can grant it. */
    data class Denied(val permanently: Boolean) : PermissionResult

    /** Android 11 and older only: BLE scans return nothing while Location is off. */
    data object LocationOff : PermissionResult

    data object BluetoothOff : PermissionResult

    /** iOS only: Bluetooth is starting up or resetting, so a new try in a moment should work. */
    data object BluetoothNotReady : PermissionResult
}

/**
 * The default where no platform implementation is wired, such as previews. It answers
 * "granted" so the next step, `UnavailableRingTransport`, explains what's missing (this part
 * isn't built yet) instead of sending the user to settings that can't fix it.
 */
class UnavailableBlePermissions : BlePermissions {
    override suspend fun ensureGranted(): PermissionResult = PermissionResult.Granted
}
