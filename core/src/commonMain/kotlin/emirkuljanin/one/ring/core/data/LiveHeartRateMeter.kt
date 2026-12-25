package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.LiveSignal
import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.demo.DemoConnectedRing
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.PairedRingStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Heart → "Live heart rate" (docs/product.md): the pulse beat by beat, for up to a minute. Nothing is stored.
 * **Tier 2**: it changes what the ring measures while it runs, so call it only after the user confirmed, never by
 * itself. Running it on the real ring is a hard stop (ring-safety skill).
 */
interface LiveHeartRateMeter {
    /**
     * Ends by itself, or as soon as [untilStopped] returns. Cancelling the caller stops it just as well: the ring's
     * mode is always put back while the link holds. Every run ends in a result, never an exception (except
     * cancellation).
     * @param onSignal called from a background thread
     */
    suspend fun measure(untilStopped: suspend () -> Unit, onSignal: (LiveSignal) -> Unit): LiveResult
}

sealed interface LiveResult {
    /** @param putBack false: the ring may still be measuring live. The next sync asks it. */
    data class Done(val putBack: Boolean) : LiveResult

    /** The ring was never told to measure, or the link broke off after [LiveSignal.Started]. */
    data class Failed(val error: RingError) : LiveResult

    /** This phone has no key for the ring, or can't read it. Nothing was sent. */
    data object NoKey : LiveResult

    /** Another task holds the ring link. */
    data object Busy : LiveResult

    /** No ring is linked. The screen doesn't offer it then. */
    data object NotAvailable : LiveResult
}

/**
 * @param ringCore the switching core: with demo data it makes up the beats, and no link is made
 * @param scope app-scoped: when the screen is left, the ring still has to be put back
 */
class DefaultLiveHeartRateMeter(
    private val ringCore: RingCore,
    private val connector: RingConnector,
    private val keyVault: KeyVault,
    private val pairedRingStore: PairedRingStore,
    private val isDemo: suspend () -> Boolean,
    private val scope: CoroutineScope,
) : LiveHeartRateMeter {
    override suspend fun measure(untilStopped: suspend () -> Unit, onSignal: (LiveSignal) -> Unit): LiveResult {
        val stopped = CompletableDeferred<Unit>()
        val run = scope.async {
            guarded(LiveResult::Failed) {
                if (isDemo()) {
                    val report = ringCore.measureLive(DemoConnectedRing, keyHex = "", stopped::await, onSignal)
                    LiveResult.Done(report.putBack)
                } else {
                    pairedRingStore.read().ring?.let { measure(it, stopped, onSignal) } ?: LiveResult.NotAvailable
                }
            }
        }
        return try {
            coroutineScope {
                val stopping = launch {
                    untilStopped()
                    stopped.complete(Unit)
                }
                run.await().also { stopping.cancel() }
            }
        } finally {
            stopped.complete(Unit) // the caller left
        }
    }

    private suspend fun measure(
        ring: PairedRing,
        stopped: CompletableDeferred<Unit>,
        onSignal: (LiveSignal) -> Unit,
    ): LiveResult {
        // Only ever a local variable (ring-safety skill).
        val key = keyVault.loadReadable(ring.serial) ?: return LiveResult.NoKey
        return connector.withRing(RingTarget.Remembered(ring.peripheralId)) { link ->
            LiveResult.Done(ringCore.measureLive(link, key, stopped::await, onSignal).putBack)
        } ?: LiveResult.Busy
    }
}
