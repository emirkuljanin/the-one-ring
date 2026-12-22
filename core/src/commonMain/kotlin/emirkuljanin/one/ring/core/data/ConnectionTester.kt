package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.ble.toRingError
import emirkuljanin.one.ring.core.security.redactSerial
import emirkuljanin.one.ring.core.settings.PairedRingStore
import kotlinx.coroutines.CancellationException

/**
 * Diagnostics → "Test connection" (docs/product.md): connect, subscribe, read the serial, disconnect.
 * **Tier 0**: no auth, no pairing, nothing changes on the ring, so it's safe on a ring that's still
 * provisioned to another app (expect `BondRequired` or a dropped link there).
 */
interface ConnectionTester {
    suspend fun run(): ConnectionTestResult
}

sealed interface ConnectionTestResult {
    /** [serialTail] is already redacted ("…1234"). */
    data class Connected(val serialTail: String) : ConnectionTestResult

    /**
     * [toPairedRing]: the test targeted this phone's own paired ring. A dropped link or a missing
     * bond is expected from a ring that belongs to another app, but a real problem on our own ring.
     */
    data class Failed(
        val error: RingError,
        val toPairedRing: Boolean = false,
    ) : ConnectionTestResult

    /** A sync (or pairing) holds the ring link; only one connection at a time. */
    data object Busy : ConnectionTestResult
}

/**
 * [ConnectionTester] over the **real** core: it tests the Bluetooth link and the Rust session
 * even in demo mode, where [SyncCoordinator] uses synthetic data.
 * Connects to the paired ring when there is one, otherwise to the nearest ring. Every run ends in a
 * result, never an exception (except cancellation).
 */
class DefaultConnectionTester(
    private val realCore: RingCore,
    private val connector: RingConnector,
    private val pairedRingStore: PairedRingStore,
) : ConnectionTester {
    @Suppress("TooGenericExceptionCaught") // the last line of defence, like SyncCoordinator.runSync
    override suspend fun run(): ConnectionTestResult {
        var paired = false
        return try {
            val ring = pairedRingStore.read().ring
            paired = ring != null
            connectAndRead(ring?.let { RingTarget.Remembered(it.peripheralId) } ?: RingTarget.Nearby)
                ?: ConnectionTestResult.Busy
        } catch (e: CancellationException) {
            throw e
        } catch (e: TransportError) {
            ConnectionTestResult.Failed(e.toRingError(), paired)
        } catch (e: RingError) {
            ConnectionTestResult.Failed(e, paired)
        } catch (e: Exception) {
            // A fixed message with the type only: an unexpected message could carry a path.
            ConnectionTestResult.Failed(
                RingError.Internal("unexpected error (${e::class.simpleName ?: "unknown"})"),
                paired,
            )
        }
    }

    /** Null when another task holds the ring link. */
    private suspend fun connectAndRead(target: RingTarget): ConnectionTestResult? = connector.withRing(target) { ring ->
        ConnectionTestResult.Connected(redactSerial(realCore.readSerial(ring)))
    }
}
