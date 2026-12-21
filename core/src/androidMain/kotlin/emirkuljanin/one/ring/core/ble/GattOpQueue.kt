package emirkuljanin.one.ring.core.ble

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** The kinds of GATT operation, so a callback only completes the operation it belongs to. */
internal enum class GattOp(val label: String) {
    Mtu("mtu"),
    Discover("discover"),
    Subscribe("subscribe"),
    Write("write"),
}

/**
 * **One GATT operation at a time** (ble-transport skill → Android). [run] holds a mutex and waits
 * for the callback of *that* operation: [complete] ignores a callback of another kind, so a late
 * callback from a timed-out operation (an MTU answer arriving during discovery) can't finish the
 * next one. Plain Kotlin, so it's tested on the JVM without Bluetooth.
 */
internal class GattOpQueue(
    private val timeout: Duration = 10.seconds,
    private val busyBackoff: List<Duration> = listOf(50.milliseconds, 100.milliseconds, 200.milliseconds),
) {
    private class Pending(
        val op: GattOp,
        val done: CompletableDeferred<Int>,
    )

    private val lock = Mutex()

    @Volatile private var pending: Pending? = null

    /**
     * Runs one operation and returns its callback status. [start] returns whether Android accepted
     * the request; a busy stack is retried with [busyBackoff].
     */
    suspend fun run(op: GattOp, start: () -> Boolean): Int = lock.withLock {
        val current = Pending(op, CompletableDeferred())
        pending = current
        try {
            var accepted = start()
            for (backoff in busyBackoff) {
                if (accepted) break
                delay(backoff)
                accepted = start()
            }
            if (!accepted) throw TransportError.Gatt(op.label, NOT_STARTED)
            withTimeoutOrNull(timeout) { current.done.await() } ?: throw TransportError.Timeout(op.label)
        } finally {
            pending = null
        }
    }

    /** A callback of kind [op] arrived. It completes only a pending operation of the same kind. */
    fun complete(op: GattOp, status: Int) {
        val current = pending ?: return
        if (current.op == op) current.done.complete(status)
    }

    /** The link is gone: the pending operation, whatever it is, fails with [error]. */
    fun fail(error: Throwable) {
        pending?.done?.completeExceptionally(error)
    }

    companion object {
        /** Android refused to start the operation (busy after the retries, or not connected). */
        const val NOT_STARTED = -2
    }
}
