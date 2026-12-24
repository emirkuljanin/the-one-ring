package emirkuljanin.one.ring.core.ble

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.security.redactId
import kotlinx.coroutines.flow.Flow

/**
 * The platform's BLE link to the ring (ble-transport skill). It **only moves bytes**: auth, sync
 * and storage happen in Rust, and `core/ffi/RingSessionAdapter` does the bridging.
 * Implementations: `AndroidRingTransport` (`BluetoothGatt`) and `IosRingTransport` (CoreBluetooth). Both
 * keep their state in [RingLinkState] and run their operations through [GattOpQueue].
 */
interface RingTransport {
    /** Scan (or connect directly to the remembered ring), connect, set the MTU, discover and subscribe. */
    suspend fun connect(target: RingTarget): ConnectedRing
}

/** Which ring to connect to. */
sealed interface RingTarget {
    /**
     * The paired ring, by the [peripheralId] stored in `PairedRingStore`, connected directly
     * without scanning (sync, including background sync). [toString] redacts the ID.
     *
     * @param bondedOnly fail with [TransportError.BondRequired] instead of letting the phone show its
     *   pairing dialog (background sync, and opening the app). Android only: iOS doesn't tell apps about bonds.
     */
    data class Remembered(
        val peripheralId: String,
        val bondedOnly: Boolean = false,
    ) : RingTarget {
        override fun toString(): String = "Remembered(${redactId(peripheralId)})"
    }

    /**
     * Scan for the nearest ring (20 s): pairing, and Diagnostics' tier-0 "Test connection" on a
     * phone that isn't paired yet. The transport can't tell whether that ring was reset.
     */
    data object Nearby : RingTarget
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

/** Link failures. Only `:core` sees these: [toRingError] maps them to the [RingError] the UI sees. */
sealed class TransportError(message: String) : Exception(message) {
    class PermissionMissing : TransportError("Bluetooth permission missing")

    class BluetoothOff : TransportError("Bluetooth is off")

    /** iOS only: the phone's Bluetooth is starting up or resetting. */
    class BluetoothNotReady : TransportError("Bluetooth isn't ready yet")

    class LocationOff : TransportError("Location is off (needed for BLE scans on Android 11 and older)")

    class NotFound : TransportError("ring not found")

    class BondRequired(message: String = "the ring needs to be bonded: accept the pairing request") :
        TransportError(message)

    class Timeout(val operation: String) : TransportError("timed out: $operation")

    class Gatt(
        val operation: String,
        val status: Int,
    ) : TransportError("GATT error $status during $operation")

    companion object {
        /** The [Gatt.operation] of an unrequested disconnect: the link dropped. */
        const val LINK = "link"

        /** The operation of a [Timeout] or [Gatt] while connecting: the ring wasn't reached. */
        const val CONNECT = "connect"
    }
}

/**
 * Maps a transport failure to the error the UI sees. A dropped link is [RingError.Interrupted]:
 * retryable for sync, and the expected answer from a ring that belongs to another app.
 */
fun TransportError.toRingError(): RingError {
    if (this is TransportError.Gatt && operation == TransportError.LINK) return RingError.Interrupted("link dropped")
    val kind = when (this) {
        is TransportError.PermissionMissing -> RingError.Transport.Kind.PermissionMissing
        is TransportError.BluetoothOff -> RingError.Transport.Kind.BluetoothOff
        is TransportError.BluetoothNotReady -> RingError.Transport.Kind.BluetoothNotReady
        is TransportError.LocationOff -> RingError.Transport.Kind.LocationOff
        is TransportError.NotFound -> RingError.Transport.Kind.NotFound
        is TransportError.BondRequired -> RingError.Transport.Kind.BondRequired
        is TransportError.Timeout -> RingError.Transport.Kind.Timeout
        is TransportError.Gatt -> RingError.Transport.Kind.Gatt
    }
    return RingError.Transport(kind, message ?: kind.name)
}

/** The default where no platform transport is wired, such as previews (docs/product.md → Building ahead). */
class UnavailableRingTransport : RingTransport {
    override suspend fun connect(target: RingTarget): ConnectedRing = throw RingError.NotBuiltYet("The Bluetooth link")
}
