package emirkuljanin.one.ring.core.ble

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * [RingTransport] on Android `BluetoothGatt` (ble-transport skill → Android). It only moves bytes.
 * - [RingTarget.Remembered]: connects straight to the stored address (no scan, also in background).
 * - [RingTarget.Nearby]: scans for 20 s for the ring, never the charging case.
 * - Status 133 (`GATT_ERROR`) or 257 (`GATT_FAILURE`) while connecting: close, wait about 1 s,
 *   reconnect (at most 3 tries). Any other status fails at once.
 * - Bonding is left to the OS: a missing bond surfaces as [TransportError.BondRequired]. With
 *   `bondedOnly` that's checked before connecting, because subscribing would show the pairing dialog.
 *
 * Reference: open_health `apps/android/.../ble/BleTransport.kt` (MIT, Thomas Marchand), rewritten
 * for this contract.
 */
@SuppressLint("MissingPermission") // checked in connect() before any Bluetooth call that needs it
class AndroidRingTransport(private val context: Context) : RingTransport {
    override suspend fun connect(target: RingTarget): ConnectedRing {
        if (!hasPermissions()) throw TransportError.PermissionMissing()
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null || !adapter.isEnabled) throw TransportError.BluetoothOff()
        val device = when (target) {
            is RingTarget.Remembered -> remembered(adapter, target)
            RingTarget.Nearby -> scan(adapter)
        }
        return openWithRetries(device)
    }

    private fun remembered(adapter: BluetoothAdapter, target: RingTarget.Remembered): BluetoothDevice {
        if (!BluetoothAdapter.checkBluetoothAddress(target.peripheralId)) throw TransportError.NotFound()
        val device = adapter.getRemoteDevice(target.peripheralId)
        if (target.bondedOnly && device.bondState != BluetoothDevice.BOND_BONDED) {
            throw TransportError.BondRequired("this phone isn't bonded with the ring")
        }
        return device
    }

    @Suppress("SwallowedException") // Retryable carries only its status, which the final error keeps
    private suspend fun openWithRetries(device: BluetoothDevice): ConnectedRing {
        var attempt = 1
        while (true) {
            try {
                return GattLink.open(context, device)
            } catch (e: GattLink.Retryable) {
                if (attempt == MAX_ATTEMPTS) throw TransportError.Gatt(TransportError.CONNECT, e.status)
                attempt++
                delay(RETRY_DELAY)
            }
        }
    }

    /** The first ring the scanner sees, or [TransportError.NotFound] after the timeout. */
    private suspend fun scan(adapter: BluetoothAdapter): BluetoothDevice {
        val scanner = adapter.bluetoothLeScanner ?: throw TransportError.BluetoothOff()
        val found = CompletableDeferred<BluetoothDevice>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val record = result.scanRecord
                val uuids = record?.serviceUuids.orEmpty().map { it.uuid.toString() }
                if (OuraGatt.isRing(record?.deviceName, uuids)) found.complete(result.device)
            }

            override fun onScanFailed(errorCode: Int) {
                found.completeExceptionally(TransportError.Gatt("scan", errorCode))
            }
        }
        scanner.startOrBluetoothOff(callback)
        try {
            return withTimeoutOrNull(SCAN_TIMEOUT) { found.await() } ?: throw TransportError.NotFound()
        } finally {
            scanner.stopQuietly(callback)
        }
    }

    /** Android throws IllegalStateException when the adapter is off: that's Bluetooth off, not a crash. */
    @Suppress("SwallowedException") // the cause is fully described by BluetoothOff
    private fun BluetoothLeScanner.startOrBluetoothOff(callback: ScanCallback) {
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        try {
            startScan(null, settings, callback)
        } catch (_: IllegalStateException) {
            throw TransportError.BluetoothOff()
        }
    }

    /** Stopping must never hide the scan's own result: if Bluetooth went off, the scan is gone anyway. */
    private fun BluetoothLeScanner.stopQuietly(callback: ScanCallback) {
        try {
            stopScan(callback)
        } catch (_: IllegalStateException) {
            // The adapter turned off mid-scan; there's nothing left to stop.
        }
    }

    /** API 31+: SCAN and CONNECT. API 26–30: fine location (BLUETOOTH and ADMIN are install-time). */
    private fun hasPermissions(): Boolean {
        val needed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        return needed.all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }

    private companion object {
        val SCAN_TIMEOUT = 20.seconds
        val RETRY_DELAY = 1.seconds
        const val MAX_ATTEMPTS = 3
    }
}
