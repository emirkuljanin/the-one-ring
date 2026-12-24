package emirkuljanin.one.ring.core.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration.Companion.seconds

/**
 * One `BluetoothGatt` connection to the ring (ble-transport skill → Android). It only moves bytes.
 * - **One GATT operation at a time**: [GattOpQueue] runs one operation at a time and matches each
 *   callback to its kind; once the link drops, every later operation fails at once.
 * - `frames` ends when the link closes: normally after [close], with a [TransportError] when the
 *   link drops. `RingSessionAdapter` then stops the Rust session at once.
 *
 * Permissions are checked by [AndroidRingTransport] before a link is opened.
 */
@SuppressLint("MissingPermission") // AndroidRingTransport checks BLUETOOTH_CONNECT before opening a link
internal class GattLink private constructor(private val device: BluetoothDevice) : ConnectedRing {
    private lateinit var gatt: BluetoothGatt
    private val state = RingLinkState()
    private val ops get() = state.ops
    private var writeCharacteristic: BluetoothGattCharacteristic? = null

    override val peripheralId: String get() = device.address
    override val frames: Flow<ByteArray> = state.frames

    /** The link failed in a way that reconnecting may fix: 133 (`GATT_ERROR`) or 257 (`GATT_FAILURE`). */
    class Retryable(val status: Int) : Exception("GATT status $status")

    override suspend fun write(frame: ByteArray) {
        val characteristic = writeCharacteristic ?: throw TransportError.Gatt("write", NO_STATUS)
        val status = ops.run(GattOp.Write) { gatt.writeWithResponse(characteristic, frame) }
        if (status != BluetoothGatt.GATT_SUCCESS) throw TransportError.Gatt("write", status)
    }

    override fun close() {
        state.close()
        if (::gatt.isInitialized) {
            gatt.disconnect()
            gatt.close()
        }
    }

    /** Connect, MTU (best effort), discover, then subscribe to the notify characteristics. */
    private suspend fun setUp() {
        state.awaitConnected(CONNECT_TIMEOUT)
        try {
            ops.run(GattOp.Mtu) { gatt.requestMtu(AndroidGattIds.MTU).asStart() }
        } catch (_: TransportError.Timeout) {
            // Keep the default MTU: slower, but it works.
        }
        requireSuccess("discover", ops.run(GattOp.Discover) { gatt.discoverServices().asStart() })
        val service = gatt.getService(AndroidGattIds.SERVICE) ?: throw TransportError.NotFound()
        writeCharacteristic = service.writeCharacteristic()
        subscribe(service)
    }

    /**
     * Subscribes to every notify characteristic the ring has. 0003, the main channel, is required:
     * without it every reply would be lost and the failure would only show as a Rust timeout.
     */
    private suspend fun subscribe(service: BluetoothGattService) {
        val notify = AndroidGattIds.NOTIFY.mapNotNull { service.getCharacteristic(it) }
        if (!OuraGatt.hasMainChannel(
                notify.map {
                    it.uuid.toString()
                },
            )
        ) {
            throw TransportError.Gatt("discover", NO_STATUS)
        }
        for (characteristic in notify) {
            if (!gatt.setCharacteristicNotification(characteristic, true)) {
                throw TransportError.Gatt("subscribe", NO_STATUS)
            }
            // A notify characteristic without a CCCD needs only setCharacteristicNotification.
            characteristic.getDescriptor(AndroidGattIds.CCCD)?.let { cccd ->
                val enable = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                // The first CCCD write may wait while Android shows its pairing dialog: give it time.
                val status = ops.run(GattOp.Subscribe, SUBSCRIBE_TIMEOUT) { gatt.writeDescriptorValue(cccd, enable) }
                requireSuccess("subscribe", status)
            }
        }
    }

    /** Binder threads: everything here is a thread-safe hand-off. */
    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> when (status) {
                    BluetoothGatt.GATT_SUCCESS -> state.onConnected()

                    // Only 133 / GATT_FAILURE are worth reconnecting for; anything else surfaces at once.
                    in RETRYABLE -> state.onConnectFailed(Retryable(status))

                    else -> state.onConnectFailed(TransportError.Gatt(TransportError.CONNECT, status))
                }

                BluetoothProfile.STATE_DISCONNECTED -> {
                    val error = TransportError.Gatt(TransportError.LINK, status)
                    if (status in RETRYABLE) state.onConnectFailed(Retryable(status)) // no-op once connected
                    state.onLost(error)
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            ops.complete(GattOp.Mtu, status)
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            ops.complete(GattOp.Discover, status)
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            ops.complete(GattOp.Subscribe, status)
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            ops.complete(GattOp.Write, status)
        }

        /** API 33+. */
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            state.onFrame(value.copyOf())
        }

        /** API 26–32 (on 33+ Android calls the overload above instead). */
        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                characteristic.value?.let { state.onFrame(it.copyOf()) }
            }
        }
    }

    companion object {
        private val CONNECT_TIMEOUT = 15.seconds
        private val SUBSCRIBE_TIMEOUT = 60.seconds
        private const val NO_STATUS = GattOpQueue.NO_STATUS
        private const val GATT_ERROR = 133
        private const val GATT_FAILURE = 257
        private const val INSUFFICIENT_AUTHENTICATION = 5
        private const val INSUFFICIENT_ENCRYPTION = 15
        private val RETRYABLE = setOf(GATT_ERROR, GATT_FAILURE)

        /** Opens and sets up a link. If set-up fails for any reason, the GATT is closed first. */
        suspend fun open(context: Context, device: BluetoothDevice): GattLink {
            val link = GattLink(device)
            link.gatt = device.connectGatt(context, false, link.callback, BluetoothDevice.TRANSPORT_LE)
                ?: throw TransportError.Gatt(TransportError.CONNECT, NO_STATUS)
            var ready = false
            try {
                link.setUp()
                ready = true
            } finally {
                if (!ready) link.close()
            }
            return link
        }

        private fun BluetoothGattService.writeCharacteristic(): BluetoothGattCharacteristic =
            getCharacteristic(AndroidGattIds.WRITE) ?: throw TransportError.Gatt("discover", NO_STATUS)

        /** A failed CCCD write because of encryption means the OS bond is missing. */
        private fun requireSuccess(operation: String, status: Int) {
            when (status) {
                BluetoothGatt.GATT_SUCCESS -> Unit
                INSUFFICIENT_AUTHENTICATION, INSUFFICIENT_ENCRYPTION -> throw TransportError.BondRequired()
                else -> throw TransportError.Gatt(operation, status)
            }
        }
    }
}

// API 33 added value-passing overloads that return a status code; older versions set the value on
// the object first and only say true or false, so a refusal there is treated as "busy, retry".

private fun Boolean.asStart(): GattStart = if (this) GattStart.Accepted else GattStart.Busy

/** What an API 33+ start call's status code means for [GattOpQueue]. */
internal fun statusToStart(code: Int): GattStart = when (code) {
    BluetoothStatusCodes.SUCCESS -> GattStart.Accepted
    BluetoothStatusCodes.ERROR_GATT_WRITE_REQUEST_BUSY -> GattStart.Busy
    else -> GattStart.Refused(code)
}

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
private fun BluetoothGatt.writeWithResponse(characteristic: BluetoothGattCharacteristic, value: ByteArray): GattStart =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        statusToStart(writeCharacteristic(characteristic, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT))
    } else {
        characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        characteristic.value = value
        writeCharacteristic(characteristic).asStart()
    }

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
private fun BluetoothGatt.writeDescriptorValue(descriptor: BluetoothGattDescriptor, value: ByteArray): GattStart =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        statusToStart(writeDescriptor(descriptor, value))
    } else {
        descriptor.value = value
        writeDescriptor(descriptor).asStart()
    }
