package emirkuljanin.one.ring.core.ble

import kotlinx.coroutines.sync.Mutex

/**
 * **One link to the ring at a time**, app-wide. Sync, Diagnostics' connection test and (later)
 * pairing each open their connection inside [tryWithLink]. Two GATT clients on the same ring would
 * see each other's notifications, so a second caller gets `null` (busy) instead of waiting.
 * `AppContainer` owns the single instance.
 */
class RingLinkGate {
    private val mutex = Mutex()

    /** Runs [block] while holding the link, or returns null right away if someone else holds it. */
    suspend fun <T : Any> tryWithLink(block: suspend () -> T): T? {
        if (!mutex.tryLock()) return null
        try {
            return block()
        } finally {
            mutex.unlock()
        }
    }

    val isBusy: Boolean get() = mutex.isLocked
}
