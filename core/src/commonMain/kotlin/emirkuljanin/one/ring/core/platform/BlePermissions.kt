package emirkuljanin.one.ring.core.platform

/**
 * Asks for what BLE needs (ble-transport skill → Permissions). Activity-bound on Android, so it's
 * implemented in `:androidApp` (`AndroidBlePermissions`); the API-level branch lives only there.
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
}

/**
 * Production stand-in where no platform implementation is wired yet (iOS until phase 4). It answers
 * "granted" so the next step, `UnavailableRingTransport`, explains what's missing ("Coming in a
 * later phase") instead of sending the user to settings that can't fix it.
 */
class UnavailableBlePermissions : BlePermissions {
    override suspend fun ensureGranted(): PermissionResult = PermissionResult.Granted
}
