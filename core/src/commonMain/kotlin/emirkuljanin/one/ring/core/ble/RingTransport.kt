package emirkuljanin.one.ring.core.ble

import emirkuljanin.one.ring.core.RingError
import kotlinx.coroutines.flow.Flow

/**
 * The platform's BLE link to the ring (ble-transport skill). It **only moves bytes**: auth, sync
 * and storage happen in Rust, and `core/ffi/RingSessionAdapter` does the bridging.
 * Implementations: Android `BluetoothGatt` and iOS CoreBluetooth (not built yet, so production
 * uses [UnavailableRingTransport]).
 */
interface RingTransport {
    /** Scan (or connect directly to the remembered ring), connect, set the MTU, discover and subscribe. */
    suspend fun connect(target: RingTarget = RingTarget.Remembered): ConnectedRing
}

/** Which ring to connect to. */
sealed interface RingTarget {
    /** The peripheral stored in `PairedRingStore`, connected directly without scanning. */
    data object Remembered : RingTarget

    /** Scan for a factory-reset ring (pairing only). */
    data object AnyResetRing : RingTarget
}

/** A connected, subscribed ring. Closing it disconnects. */
interface ConnectedRing : AutoCloseable {
    /** Android MAC or iOS UUID. Sensitive: log it only through `redactId`. */
    val peripheralId: String

    /**
     * Every notification from the notify characteristics 0003–0006, in arrival order. It completes
     * when the link closes, or fails with a [TransportError]; the session then stops at once.
     */
    val frames: Flow<ByteArray>

    /** One write-with-response to characteristic 0002. Calls are serialized by the caller. */
    suspend fun write(frame: ByteArray)
}

/** Link failures. Only `:core` sees these: they're mapped to [RingError.Transport] for the UI. */
sealed class TransportError(message: String) : Exception(message) {
    class PermissionMissing : TransportError("Bluetooth permission missing")

    class BluetoothOff : TransportError("Bluetooth is off")

    class LocationOff : TransportError("Location is off (needed for BLE scans on Android 11 and older)")

    class NotFound : TransportError("ring not found")

    class BondRequired : TransportError("the ring needs to be bonded: accept the pairing request")

    class Timeout(val operation: String) : TransportError("timed out: $operation")

    class Gatt(
        val operation: String,
        val status: Int,
    ) : TransportError("GATT error $status during $operation")
}

/** Maps a transport failure to the error the UI sees. */
fun TransportError.toRingError(): RingError.Transport {
    val kind = when (this) {
        is TransportError.PermissionMissing -> RingError.Transport.Kind.PermissionMissing
        is TransportError.BluetoothOff -> RingError.Transport.Kind.BluetoothOff
        is TransportError.LocationOff -> RingError.Transport.Kind.LocationOff
        is TransportError.NotFound -> RingError.Transport.Kind.NotFound
        is TransportError.BondRequired -> RingError.Transport.Kind.BondRequired
        is TransportError.Timeout -> RingError.Transport.Kind.Timeout
        is TransportError.Gatt -> RingError.Transport.Kind.Gatt
    }
    return RingError.Transport(kind, message ?: kind.name)
}

/** Production stand-in until the platform transports exist (docs/product.md → Building ahead). */
class UnavailableRingTransport : RingTransport {
    override suspend fun connect(target: RingTarget): ConnectedRing = throw RingError.NotBuiltYet("The Bluetooth link")
}
