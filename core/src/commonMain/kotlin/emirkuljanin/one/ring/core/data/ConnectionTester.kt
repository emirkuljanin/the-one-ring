package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.ble.RingTransport
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.ble.toRingError
import emirkuljanin.one.ring.core.security.redactSerial
import emirkuljanin.one.ring.core.settings.PairedRingStore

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

    data class Failed(val error: RingError) : ConnectionTestResult

    /** A sync holds the link; only one connection at a time. */
    data object Busy : ConnectionTestResult
}

/**
 * [ConnectionTester] over the **real** core: it tests the Bluetooth link and the Rust session
 * even in demo mode, where [SyncCoordinator] uses synthetic data.
 * Connects to the paired ring when there is one, otherwise to the nearest ring.
 */
class DefaultConnectionTester(
    private val realCore: RingCore,
    private val transport: RingTransport,
    private val pairedRingStore: PairedRingStore,
    private val syncCoordinator: SyncCoordinator,
) : ConnectionTester {
    override suspend fun run(): ConnectionTestResult {
        if (syncCoordinator.state.value.isSyncing) return ConnectionTestResult.Busy
        return try {
            val target = pairedRingStore.current()?.let { RingTarget.Remembered(it.peripheralId) } ?: RingTarget.Nearby
            transport.connect(target).use { ring ->
                ConnectionTestResult.Connected(redactSerial(realCore.readSerial(ring)))
            }
        } catch (e: TransportError) {
            ConnectionTestResult.Failed(e.toRingError())
        } catch (e: RingError) {
            ConnectionTestResult.Failed(e)
        }
    }
}
