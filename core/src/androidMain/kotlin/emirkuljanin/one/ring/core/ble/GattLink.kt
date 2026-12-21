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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * One `BluetoothGatt` connection to the ring (ble-transport skill → Android). It only moves bytes.
 * - **One GATT operation at a time**: [op] holds a mutex and waits for that operation's callback.
 * - `frames` ends when the link closes: normally after [close], with a [TransportError] when the
 *   link drops. `RingSessionAdapter` then stops the Rust session at once.
 *
 * Permissions are checked by [AndroidRingTransport] before a link is opened.
 */
@SuppressLint("MissingPermission") // AndroidRingTransport checks BLUETOOTH_CONNECT before opening a link
internal class GattLink private constructor(private val device: BluetoothDevice) : ConnectedRing {
    private lateinit var gatt: BluetoothGatt
    private val opLock = Mutex()

    @Volatile private var pending: CompletableDeferred<Int>? = null

    @Volatile private var closing = false
    private val connected = CompletableDeferred<Unit>()
    private val inbound = Channel<ByteArray>(Channel.UNLIMITED) // frames must never drop
    private var writeCharacteristic: BluetoothGattCharacteristic? = null

    override val peripheralId: String get() = device.address
    override val frames: Flow<ByteArray> = inbound.receiveAsFlow()

    /** The link failed in a way that reconnecting may fix (status 133 / `GATT_ERROR`). */
    class Retryable(val status: Int) : Exception("GATT status $status")

    override suspend fun write(frame: ByteArray) {
        val characteristic = writeCharacteristic ?: throw TransportError.Gatt("write", NO_STATUS)
        val status = op("write") { gatt.writeWithResponse(characteristic, frame) }
        if (status != BluetoothGatt.GATT_SUCCESS) throw TransportError.Gatt("write", status)
    }

    override fun close() {
        closing = true
        pending?.completeExceptionally(TransportError.Gatt("link", NO_STATUS))
        inbound.close()
        if (::gatt.isInitialized) {
            gatt.disconnect()
            gatt.close()
        }
    }

    /** Connect, MTU (best effort), discover, then subscribe to all four notify characteristics. */
    private suspend fun setUp() {
        withTimeoutOrNull(CONNECT_TIMEOUT) { connected.await() } ?: throw TransportError.Timeout("connect")
        try {
            op("mtu") { gatt.requestMtu(OuraGatt.MTU) }
        } catch (_: TransportError.Timeout) {
            // Keep the default MTU: slower, but it works.
        }
        requireSuccess("discover", op("discover") { gatt.discoverServices() })
        val service = gatt.getService(OuraGatt.SERVICE) ?: throw TransportError.NotFound()
        writeCharacteristic = service.writeCharacteristic()
        for (characteristic in OuraGatt.NOTIFY.mapNotNull { service.getCharacteristic(it) }) {
            gatt.setCharacteristicNotification(characteristic, true)
            // A notify characteristic without a CCCD needs only setCharacteristicNotification.
            characteristic.getDescriptor(OuraGatt.CCCD)?.let { cccd ->
                val enable = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                requireSuccess("subscribe", op("subscribe") { gatt.writeDescriptorValue(cccd, enable) })
            }
        }
    }

    /**
     * Runs one GATT operation and returns its callback status. [start] returns whether Android
     * accepted the request; a busy stack is retried with backoff (50, 100, 200 ms).
     */
    private suspend fun op(name: String, start: () -> Boolean): Int = opLock.withLock {
        val done = CompletableDeferred<Int>()
        pending = done
        try {
            var accepted = start()
            for (backoff in BUSY_BACKOFF) {
                if (accepted) break
                delay(backoff)
                accepted = start()
            }
            if (!accepted) throw TransportError.Gatt(name, BUSY)
            withTimeoutOrNull(OP_TIMEOUT) { done.await() } ?: throw TransportError.Timeout(name)
        } finally {
            pending = null
        }
    }

    /** Binder threads: everything here is a thread-safe hand-off. */
    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED ->
                    if (status == BluetoothGatt.GATT_SUCCESS) {
                        connected.complete(Unit)
                    } else {
                        connected.completeExceptionally(Retryable(status))
                    }

                BluetoothProfile.STATE_DISCONNECTED -> {
                    val error = TransportError.Gatt("link", status)
                    if (!connected.isCompleted) {
                        connected.completeExceptionally(if (status in RETRYABLE) Retryable(status) else error)
                    }
                    pending?.completeExceptionally(error)
                    if (closing) inbound.close() else inbound.close(error)
                }
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            pending?.complete(status)
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            pending?.complete(status)
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            pending?.complete(status)
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            pending?.complete(status)
        }

        /** API 33+. */
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            inbound.trySend(value.copyOf())
        }

        /** API 26–32 (on 33+ Android calls the overload above instead). */
        @Deprecated("Deprecated in API 33")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                characteristic.value?.let { inbound.trySend(it.copyOf()) }
            }
        }
    }

    companion object {
        private val CONNECT_TIMEOUT = 15.seconds
        private val OP_TIMEOUT = 10.seconds
        private val BUSY_BACKOFF = listOf(50.milliseconds, 100.milliseconds, 200.milliseconds)
        private const val NO_STATUS = -1
        private const val BUSY = -2
        private const val GATT_ERROR = 133
        private const val GATT_FAILURE = 257
        private const val INSUFFICIENT_AUTHENTICATION = 5
        private const val INSUFFICIENT_ENCRYPTION = 15
        private val RETRYABLE = setOf(GATT_ERROR, GATT_FAILURE)

        /** Opens and sets up a link. If set-up fails for any reason, the GATT is closed first. */
        suspend fun open(context: Context, device: BluetoothDevice): GattLink {
            val link = GattLink(device)
            link.gatt = device.connectGatt(context, false, link.callback, BluetoothDevice.TRANSPORT_LE)
                ?: throw TransportError.Gatt("connect", NO_STATUS)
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
            getCharacteristic(OuraGatt.WRITE) ?: throw TransportError.Gatt("discover", NO_STATUS)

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

// API 33 added value-passing overloads; older versions set the value on the object first.

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
private fun BluetoothGatt.writeWithResponse(characteristic: BluetoothGattCharacteristic, value: ByteArray): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        writeCharacteristic(characteristic, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
            BluetoothStatusCodes.SUCCESS
    } else {
        characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        characteristic.value = value
        writeCharacteristic(characteristic)
    }

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
private fun BluetoothGatt.writeDescriptorValue(descriptor: BluetoothGattDescriptor, value: ByteArray): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
    } else {
        descriptor.value = value
        writeDescriptor(descriptor)
    }
