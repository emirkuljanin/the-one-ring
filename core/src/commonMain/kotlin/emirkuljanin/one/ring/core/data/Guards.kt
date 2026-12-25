package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.ble.toRingError
import emirkuljanin.one.ring.core.security.KeyVault
import kotlinx.coroutines.CancellationException

/** Runs [block] and turns every exception except cancellation into a result: callers only handle results. */
@Suppress("TooGenericExceptionCaught") // the last line of defence, like SyncCoordinator.runSync
internal suspend fun <T> guarded(failed: (RingError) -> T, block: suspend () -> T): T = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: TransportError) {
    failed(e.toRingError())
} catch (e: RingError) {
    failed(e)
} catch (e: Exception) {
    // A fixed message with the type only: an unexpected message could carry a path.
    failed(RingError.Internal("unexpected error (${e::class.simpleName ?: "unknown"})"))
}

/** Runs a best-effort step whose failure must not change the outcome of what it belongs to. */
@Suppress("TooGenericExceptionCaught") // DataStore and repositories surface IO errors of several types
internal suspend fun quietly(block: suspend () -> Unit) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        // Nothing to do: the outcome itself is known.
    }
}

/** The key, or null when there is none or it can't be read. Keep it in a local variable (ring-safety skill). */
internal suspend fun KeyVault.loadReadable(serial: String): String? = try {
    load(serial)
} catch (_: RingError.Failed) { // KeyVault's "there is an entry, but it can't be read"
    null
} catch (_: RingError.Interrupted) { // means a dropped link everywhere else
    throw RingError.Internal("the phone's key storage didn't respond")
}
