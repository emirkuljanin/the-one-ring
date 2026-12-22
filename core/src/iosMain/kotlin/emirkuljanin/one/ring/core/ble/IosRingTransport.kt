package emirkuljanin.one.ring.core.ble

import platform.CoreBluetooth.CBPeripheral
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * [RingTransport] on CoreBluetooth (ble-transport skill → iOS). It only moves bytes.
 * - [RingTarget.Remembered]: connects straight to the ring iOS knows by that identifier (no scan).
 *   iOS waits for the ring's next advertisement by itself, so this gets the scan's time as well.
 * - [RingTarget.Nearby]: scans for 20 s for the ring, never the charging case.
 * - It never shows the permission dialog: `IosBlePermissions` does, before anything connects.
 * - No reconnect loop: Android's works around its own stack's 133 error, which iOS doesn't have.
 *
 * Reference: open_health `apps/ios/OuraApp/BLETransport.swift` (MIT, Thomas Marchand), rewritten
 * for this contract.
 */
class IosRingTransport(private val bluetooth: IosBluetooth) : RingTransport {
    override suspend fun connect(target: RingTarget): ConnectedRing {
        if (!bluetooth.isAuthorized) throw TransportError.PermissionMissing()
        requireOn()
        return when (target) {
            is RingTarget.Remembered ->
                open(bluetooth.remembered(target.peripheralId), SCAN_TIMEOUT + CONNECT_TIMEOUT)

            RingTarget.Nearby -> open(bluetooth.scanForRing(SCAN_TIMEOUT), CONNECT_TIMEOUT)
        }
    }

    private suspend fun open(peripheral: CBPeripheral?, connectTimeout: Duration): ConnectedRing =
        IosGattLink.open(bluetooth, peripheral ?: throw TransportError.NotFound(), connectTimeout)

    private suspend fun requireOn() {
        val problem = when (bluetooth.settledState()) {
            BluetoothState.On -> null
            BluetoothState.Off -> TransportError.BluetoothOff()
            BluetoothState.Unauthorized -> TransportError.PermissionMissing()
            BluetoothState.Unknown -> TransportError.Timeout("bluetooth")
        }
        if (problem != null) throw problem
    }

    private companion object {
        val SCAN_TIMEOUT = 20.seconds
        val CONNECT_TIMEOUT = 15.seconds
    }
}
