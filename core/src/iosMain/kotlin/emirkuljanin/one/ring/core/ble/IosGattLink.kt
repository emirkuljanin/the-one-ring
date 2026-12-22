package emirkuljanin.one.ring.core.ble

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import platform.CoreBluetooth.CBCharacteristic
import platform.CoreBluetooth.CBCharacteristicWriteWithResponse
import platform.CoreBluetooth.CBPeripheral
import platform.CoreBluetooth.CBPeripheralDelegateProtocol
import platform.CoreBluetooth.CBService
import platform.CoreBluetooth.CBUUID
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.create
import platform.darwin.NSObject
import platform.posix.memcpy
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * One CoreBluetooth connection to the ring (ble-transport skill → iOS): the counterpart of
 * Android's `GattLink`, on the same [RingLinkState] and [GattOpQueue]. It only moves bytes.
 *
 * iOS negotiates the MTU by itself, and shows its own pairing dialog when the ring asks for a bond.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosGattLink private constructor(
    private val bluetooth: IosBluetooth,
    private val peripheral: CBPeripheral,
) : ConnectedRing {
    private val state = RingLinkState()
    private val ops get() = state.ops
    private var writeCharacteristic: CBCharacteristic? = null

    /** Completes when iOS confirms that this connection is over. */
    val gone = CompletableDeferred<Unit>()

    override val peripheralId: String = peripheral.identifier.UUIDString
    override val frames: Flow<ByteArray> = state.frames

    /** Bluetooth queue. Most callbacks share their Kotlin types, hence `@ObjCSignatureOverride`. */
    private val delegate = object : NSObject(), CBPeripheralDelegateProtocol {
        override fun peripheral(peripheral: CBPeripheral, didDiscoverServices: NSError?) {
            ops.complete(GattOp.Discover, didDiscoverServices.toStatus())
        }

        override fun peripheral(
            peripheral: CBPeripheral,
            didDiscoverCharacteristicsForService: CBService,
            error: NSError?,
        ) {
            ops.complete(GattOp.Discover, error.toStatus())
        }

        @ObjCSignatureOverride
        override fun peripheral(
            peripheral: CBPeripheral,
            didUpdateNotificationStateForCharacteristic: CBCharacteristic,
            error: NSError?,
        ) {
            ops.complete(GattOp.Subscribe, error.toStatus())
        }

        @ObjCSignatureOverride
        override fun peripheral(
            peripheral: CBPeripheral,
            didWriteValueForCharacteristic: CBCharacteristic,
            error: NSError?,
        ) {
            ops.complete(GattOp.Write, error.toStatus())
        }

        @ObjCSignatureOverride
        override fun peripheral(
            peripheral: CBPeripheral,
            didUpdateValueForCharacteristic: CBCharacteristic,
            error: NSError?,
        ) {
            if (error == null) {
                didUpdateValueForCharacteristic.value?.let { state.onFrame(it.toByteArray()) }
            } else {
                // A reply is lost, and its value is stale: end the link now, or Rust waits for a timeout.
                state.onLost(CoreBluetoothErrors.error(TransportError.LINK, error.toStatus()))
            }
        }
    }

    override suspend fun write(frame: ByteArray) {
        val characteristic = writeCharacteristic ?: throw TransportError.Gatt("write", GattOpQueue.NO_STATUS)
        val data = frame.toNSData()
        run(GattOp.Write) { peripheral.writeValue(data, characteristic, CBCharacteristicWriteWithResponse) }
    }

    override fun close() {
        state.close()
        bluetooth.send { bluetooth.cancelConnection(peripheral) }
    }

    fun onConnected() = state.onConnected()

    fun onConnectFailed(error: NSError?) =
        end(CoreBluetoothErrors.error(CoreBluetoothErrors.CONNECT, error.toLostStatus()))

    fun onDisconnected(error: NSError?) = end(CoreBluetoothErrors.error(TransportError.LINK, error.toLostStatus()))

    /** Bluetooth went off or is resetting. */
    fun onBluetoothLost(problem: TransportError) = end(problem)

    private fun end(error: TransportError) {
        state.onLost(error)
        gone.complete(Unit)
    }

    /** Connect, discover, then subscribe to the notify characteristics. */
    private suspend fun setUp(connectTimeout: Duration) {
        bluetooth.send {
            val problem = bluetooth.problem()
            if (problem == null) {
                peripheral.delegate = delegate
                bluetooth.startConnecting(peripheral)
            } else {
                onBluetoothLost(problem)
            }
        }
        state.awaitConnected(connectTimeout)
        run(GattOp.Discover) { peripheral.discoverServices(listOf(CBUUID.UUIDWithString(OuraGatt.SERVICE))) }
        val service = bluetooth.onQueue {
            peripheral.services.orEmpty().filterIsInstance<CBService>().firstOrNull { it.UUID matches OuraGatt.SERVICE }
        } ?: throw TransportError.NotFound()
        run(GattOp.Discover) { peripheral.discoverCharacteristics(null, service) }
        val channels = bluetooth.onQueue { service.channels() }
        writeCharacteristic = channels.write
        for (characteristic in channels.notify) {
            // The first subscribe may wait while iOS shows its pairing dialog: give it time.
            run(GattOp.Subscribe, SUBSCRIBE_TIMEOUT) { peripheral.setNotifyValue(true, characteristic) }
        }
    }

    private class Channels(
        val write: CBCharacteristic,
        val notify: List<CBCharacteristic>,
    )

    /** The write channel and every notify channel the ring has. 0003, the main one, is required. */
    private fun CBService.channels(): Channels {
        val found = characteristics.orEmpty().filterIsInstance<CBCharacteristic>()
        val write = found.firstOrNull { it.UUID matches OuraGatt.WRITE }
        val notify = OuraGatt.NOTIFY.mapNotNull { id -> found.firstOrNull { it.UUID matches id } }
        if (write == null || !OuraGatt.hasMainChannel(notify.map { it.UUID.UUIDString })) {
            throw TransportError.Gatt("discover", GattOpQueue.NO_STATUS)
        }
        return Channels(write, notify)
    }

    /** One operation on the Bluetooth queue. CoreBluetooth never refuses a call: errors come in the callback. */
    private suspend fun run(op: GattOp, timeout: Duration = OPERATION_TIMEOUT, start: () -> Unit) {
        val status = ops.run(op, timeout) {
            bluetooth.send(start)
            GattStart.Accepted
        }
        if (status != GattOpQueue.SUCCESS) throw CoreBluetoothErrors.error(op.label, status)
    }

    companion object {
        private val OPERATION_TIMEOUT = 10.seconds
        private val SUBSCRIBE_TIMEOUT = 60.seconds

        /** Opens and sets up a link. If set-up fails for any reason, the connection is cancelled first. */
        suspend fun open(bluetooth: IosBluetooth, peripheral: CBPeripheral, connectTimeout: Duration): IosGattLink {
            val link = bluetooth.onQueue { IosGattLink(bluetooth, peripheral) }
            bluetooth.attach(link)
            var ready = false
            try {
                link.setUp(connectTimeout)
                ready = true
            } finally {
                if (!ready) link.close()
            }
            return link
        }
    }
}

private infix fun CBUUID.matches(id: String): Boolean = UUIDString.equals(id, ignoreCase = true)

/** A callback without an error is a success... */
private fun NSError?.toStatus(): Int =
    if (this == null) GattOpQueue.SUCCESS else CoreBluetoothErrors.status(domain, code)

/** ...but a lost connection is a loss, with or without a reason. */
private fun NSError?.toLostStatus(): Int = if (this == null) GattOpQueue.NO_STATUS else toStatus()

/** Copies the bytes: CoreBluetooth may reuse its buffer for the next notification. */
@OptIn(ExperimentalForeignApi::class)
internal fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val bytes = ByteArray(size)
    if (size > 0) bytes.usePinned { memcpy(it.addressOf(0), this.bytes, length) }
    return bytes
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }
