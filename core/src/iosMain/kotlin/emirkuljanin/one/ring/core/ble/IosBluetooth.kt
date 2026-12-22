package emirkuljanin.one.ring.core.ble

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreBluetooth.CBAdvertisementDataLocalNameKey
import platform.CoreBluetooth.CBAdvertisementDataServiceUUIDsKey
import platform.CoreBluetooth.CBCentralManager
import platform.CoreBluetooth.CBCentralManagerDelegateProtocol
import platform.CoreBluetooth.CBCentralManagerOptionShowPowerAlertKey
import platform.CoreBluetooth.CBCentralManagerScanOptionAllowDuplicatesKey
import platform.CoreBluetooth.CBManager
import platform.CoreBluetooth.CBManagerAuthorization
import platform.CoreBluetooth.CBManagerAuthorizationAllowedAlways
import platform.CoreBluetooth.CBManagerAuthorizationDenied
import platform.CoreBluetooth.CBManagerAuthorizationRestricted
import platform.CoreBluetooth.CBManagerStatePoweredOn
import platform.CoreBluetooth.CBManagerStateResetting
import platform.CoreBluetooth.CBManagerStateUnauthorized
import platform.CoreBluetooth.CBManagerStateUnknown
import platform.CoreBluetooth.CBPeripheral
import platform.CoreBluetooth.CBUUID
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.NSUUID
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_queue_create
import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The app's one `CBCentralManager`, shared by [IosRingTransport] and `IosBlePermissions`.
 * - It's created on first use, never at launch: creating it is what shows iOS's permission dialog.
 * - Every call on CoreBluetooth's objects, and every callback, runs on one serial queue, as it requires.
 *   Coroutines go through [send] and [onQueue].
 * - CoreBluetooth holds its delegates weakly, so this object and the link keep them alive.
 *
 * [authorization] is a parameter so tests decide the permission, not the simulator.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosBluetooth internal constructor(private val authorization: () -> CBManagerAuthorization) {
    constructor() : this({ CBManager.authorization })

    private val queue = dispatch_queue_create("emirkuljanin.one.ring.ble", null)
    private val states = MutableStateFlow(BluetoothState.NotReady)

    @Volatile private var scan: CompletableDeferred<CBPeripheral>? = null

    @Volatile private var link: IosGattLink? = null

    /**
     * Two of these callbacks have the same Kotlin parameter types and differ only in their
     * Objective-C selector, hence `@ObjCSignatureOverride`.
     */
    private val delegate = object : NSObject(), CBCentralManagerDelegateProtocol {
        override fun centralManagerDidUpdateState(central: CBCentralManager) {
            val state = central.bluetoothState()
            states.value = state
            state.toTransportError()?.let { problem ->
                // iOS drops every link and scan without further callbacks.
                scan?.completeExceptionally(problem)
                link?.onBluetoothLost(problem)
            }
        }

        override fun centralManager(
            central: CBCentralManager,
            didDiscoverPeripheral: CBPeripheral,
            advertisementData: Map<Any?, *>,
            RSSI: NSNumber,
        ) {
            val name = advertisementData[CBAdvertisementDataLocalNameKey] as? String ?: didDiscoverPeripheral.name
            val services = (advertisementData[CBAdvertisementDataServiceUUIDsKey] as? List<*>).orEmpty()
                .mapNotNull { (it as? CBUUID)?.UUIDString }
            if (OuraGatt.isRing(name, services)) scan?.complete(didDiscoverPeripheral)
        }

        override fun centralManager(central: CBCentralManager, didConnectPeripheral: CBPeripheral) {
            linkTo(didConnectPeripheral)?.onConnected()
        }

        @ObjCSignatureOverride
        override fun centralManager(
            central: CBCentralManager,
            didFailToConnectPeripheral: CBPeripheral,
            error: NSError?,
        ) {
            linkTo(didFailToConnectPeripheral)?.onConnectFailed(error)
        }

        @ObjCSignatureOverride
        override fun centralManager(central: CBCentralManager, didDisconnectPeripheral: CBPeripheral, error: NSError?) {
            linkTo(didDisconnectPeripheral)?.onDisconnected(error)
        }
    }

    private val manager by lazy {
        // No system "Turn on Bluetooth" alert: our own screens say it.
        CBCentralManager(delegate, queue, mapOf<Any?, Any>(CBCentralManagerOptionShowPowerAlertKey to false))
    }

    internal val isAuthorized: Boolean get() = authorization() == CBManagerAuthorizationAllowedAlways

    /** iOS asks only once, so after a "no" only the Settings app can change it. */
    internal val isDenied: Boolean
        get() = authorization().let {
            it == CBManagerAuthorizationDenied || it == CBManagerAuthorizationRestricted
        }

    private fun linkTo(peripheral: CBPeripheral): IosGattLink? =
        link?.takeIf { it.peripheralId == peripheral.identifier.UUIDString }

    /**
     * The first settled state. If the app was never allowed or refused, this shows iOS's
     * permission dialog and waits for the answer; otherwise it's [BluetoothState.NotReady] when
     * iOS doesn't answer in time.
     */
    internal suspend fun settledState(): BluetoothState {
        onQueue { manager.state } // creates the manager; its state arrives through the delegate
        val mayBeAsking = !isAuthorized && !isDenied
        if (mayBeAsking) return states.first { it != BluetoothState.NotReady }
        return withTimeoutOrNull(STATE_TIMEOUT) { states.first { it != BluetoothState.NotReady } }
            ?: BluetoothState.NotReady
    }

    /** The first ring the scan sees, or null after [timeout]. */
    internal suspend fun scanForRing(timeout: Duration): CBPeripheral? {
        val found = CompletableDeferred<CBPeripheral>()
        scan = found
        return try {
            // Duplicates on: the ring's name can arrive in a later report than its first one.
            val options = mapOf<Any?, Any>(CBCentralManagerScanOptionAllowDuplicatesKey to true)
            send {
                val problem = problem()
                if (problem == null) {
                    manager.scanForPeripheralsWithServices(null, options)
                } else {
                    found.completeExceptionally(problem)
                }
            }
            withTimeoutOrNull(timeout) { found.await() }
        } finally {
            scan = null
            send { manager.stopScan() }
        }
    }

    /** A ring this iPhone has seen before, by its CoreBluetooth identifier. No scan. */
    internal suspend fun remembered(peripheralId: String): CBPeripheral? {
        if (!UUID_FORMAT.matches(peripheralId)) return null
        return onQueue {
            problem()?.let { throw it }
            manager.retrievePeripheralsWithIdentifiers(listOf(NSUUID(peripheralId))).firstOrNull() as? CBPeripheral
        }
    }

    /**
     * Makes [next] the link that receives callbacks. A link to the same ring that is still closing
     * gets a moment to finish first, so its late "disconnected" isn't taken for the new link's.
     */
    internal suspend fun attach(next: IosGattLink) {
        link?.let { previous -> withTimeoutOrNull(DISCONNECT_GRACE) { previous.gone.await() } }
        link = next
    }

    /**
     * Why CoreBluetooth would ignore a call right now, or null. Call it on the queue, right before
     * scanning or connecting: if Bluetooth went off since [settledState], no callback would follow.
     */
    internal fun problem(): TransportError? = manager.bluetoothState().toTransportError()

    internal fun startConnecting(peripheral: CBPeripheral) = manager.connectPeripheral(peripheral, null)

    internal fun cancelConnection(peripheral: CBPeripheral) = manager.cancelPeripheralConnection(peripheral)

    /** Runs [block] on the Bluetooth queue without waiting. Calls keep their order. */
    internal fun send(block: () -> Unit) = dispatch_async(queue) { block() }

    /** Runs [block] on the Bluetooth queue and returns its result. */
    internal suspend fun <T> onQueue(block: () -> T): T = suspendCancellableCoroutine { continuation ->
        dispatch_async(queue) { continuation.resumeWith(runCatching(block)) }
    }

    private companion object {
        val STATE_TIMEOUT = 5.seconds
        val DISCONNECT_GRACE = 2.seconds
        val UUID_FORMAT = Regex("[0-9A-Fa-f]{8}(-[0-9A-Fa-f]{4}){3}-[0-9A-Fa-f]{12}")
    }
}

private fun CBCentralManager.bluetoothState(): BluetoothState = when (state) {
    CBManagerStatePoweredOn -> BluetoothState.On
    CBManagerStateUnauthorized -> BluetoothState.Unauthorized
    CBManagerStateUnknown, CBManagerStateResetting -> BluetoothState.NotReady
    else -> BluetoothState.Off
}
