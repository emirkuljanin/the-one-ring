package emirkuljanin.one.ring.core.ble

import emirkuljanin.one.ring.core.platform.PermissionResult

/**
 * The phone's Bluetooth as iOS reports it. Only iOS uses it (Android asks the adapter directly), but
 * what each state means for the user is plain Kotlin, so it lives here where Windows can test it.
 */
internal enum class BluetoothState {
    /** Starting up or resetting: iOS will report another state soon. */
    NotReady,
    On,

    /** Switched off, or a device without Bluetooth, such as the simulator. */
    Off,
    Unauthorized,
    ;

    /** Why nothing can connect right now, or null when Bluetooth is [On]. */
    fun toTransportError(): TransportError? = when (this) {
        On -> null
        Off -> TransportError.BluetoothOff()
        Unauthorized -> TransportError.PermissionMissing()
        NotReady -> TransportError.BluetoothNotReady()
    }

    /** iOS asks for permission only once, so a "no" is always permanent. */
    fun toPermissionResult(): PermissionResult = when (this) {
        On -> PermissionResult.Granted
        Off -> PermissionResult.BluetoothOff
        Unauthorized -> PermissionResult.Denied(permanently = true)
        NotReady -> PermissionResult.BluetoothNotReady
    }
}
