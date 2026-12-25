package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.LiveSignal
import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.ConnectedRing
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.demo.DemoConnectedRing
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.PairedRingStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/**
 * Heart → "Live heart rate" (docs/product.md): the pulse beat by beat, for up to a minute. Nothing is stored.
 * **Tier 2**: it changes what the ring measures while it runs, so call it only after the user confirmed, never by
 * itself. Running it on the real ring is a hard stop (ring-safety skill).
 */
interface LiveHeartRateMeter {
    /**
     * Ends by itself, or as soon as [untilStopped] returns. Cancelling the caller stops it just as well: the ring's
     * mode is always put back while the link holds, and a connection that is still being made is given up. Every run
     * ends in a result, never an exception (except cancellation).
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
        val run = Run(onSignal)
        val result = scope.async { run.untilCalledOff { guarded(LiveResult::Failed) { measure(run) } } }
        return try {
            coroutineScope {
                val stopping = launch {
                    untilStopped()
                    run.stopped.complete(Unit)
                }
                result.await().also { stopping.cancel() }
            }
        } finally {
            run.stopped.complete(Unit) // the caller left
        }
    }

    private suspend fun measure(run: Run): LiveResult {
        if (isDemo()) return run.on(DemoConnectedRing, key = "")
        val ring = pairedRingStore.read().ring ?: return LiveResult.NotAvailable
        // Only ever a local variable (ring-safety skill).
        val key = keyVault.loadReadable(ring.serial) ?: return LiveResult.NoKey
        return connector.withRing(RingTarget.Remembered(ring.peripheralId)) { link ->
            try {
                run.on(link, key)
            } finally {
                // What the last sync said may be wrong now, so the Device tab must not go on showing it.
                if (run.mayStillMeasure) quietly { pairedRingStore.forgetMeasurements(ring.serial) }
            }
        } ?: LiveResult.Busy
    }

    private suspend fun Run.on(link: ConnectedRing, key: String): LiveResult {
        if (!begin()) return CALLED_OFF
        val report = ringCore.measureLive(link, key, stopped::await) { signal ->
            if (signal == LiveSignal.Started) mayStillMeasure = true
            onSignal(signal)
        }
        mayStillMeasure = !report.putBack
        return LiveResult.Done(report.putBack)
    }

    /** One measurement. Whichever comes first counts: the core gets it, or the user stops it. */
    private class Run(val onSignal: (LiveSignal) -> Unit) {
        val stopped = CompletableDeferred<Unit>()

        /** The ring was told to measure, and hasn't confirmed that it's back. */
        var mayStillMeasure = false
        private val begun = CompletableDeferred<Boolean>()

        /** From here on the core ends it, because the ring may have to be put back. False: it was called off. */
        fun begin(): Boolean = begun.complete(true)

        /** Stopped while still connecting: gives up at once, so that nobody waits for a link without a use. */
        suspend fun untilCalledOff(work: suspend () -> LiveResult): LiveResult = coroutineScope {
            val working = async { work() }
            val waiting = launch {
                stopped.await()
                if (begun.complete(false)) working.cancel()
            }
            try {
                working.await()
            } catch (e: CancellationException) {
                ensureActive() // the whole app is closing
                if (begun.isCompleted && !begun.await()) CALLED_OFF else throw e
            } finally {
                waiting.cancel()
            }
        }
    }

    private companion object {
        /** The ring was never told to measure, so it is as it was. */
        val CALLED_OFF = LiveResult.Done(putBack = true)
    }
}
