package emirkuljanin.one.ring.core.ble

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile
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

/** What the platform said when asked to start an operation (CoreBluetooth always accepts). */
internal sealed interface GattStart {
    data object Accepted : GattStart

    /** The stack is busy with another operation: worth retrying shortly. */
    data object Busy : GattStart

    /** Refused for another reason (not connected, not allowed…), with the platform's [code]. */
    data class Refused(val code: Int) : GattStart
}

/**
 * **One GATT operation at a time** (ble-transport skill), on both platforms. [run] holds a mutex and waits
 * for the callback of *that* operation:
 * - [complete] ignores a callback of another kind, so a late callback from a timed-out operation
 *   (an MTU answer arriving during discovery) can't finish the next one.
 * - [fail] is sticky: once the link is gone, every later [run] fails at once with that error
 *   instead of waiting for a callback that will never come.
 *
 * Plain Kotlin in commonMain, so it's tested on the JVM and Kotlin/Native without Bluetooth.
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

    @Volatile private var closedBy: Throwable? = null

    /**
     * Runs one operation and returns its callback status. A busy stack is retried with
     * [busyBackoff]. [timeout] can be longer for an operation that may wait on the user (a CCCD
     * write while the phone shows its pairing dialog).
     */
    suspend fun run(op: GattOp, timeout: Duration = this.timeout, start: () -> GattStart): Int = lock.withLock {
        val current = Pending(op, CompletableDeferred())
        // Publish first, then check: a fail() on the platform's callback thread either sees this operation or has
        // already set closedBy, so a link lost in between can't leave it waiting for its timeout.
        pending = current
        try {
            closedBy?.let { throw it }
            val started = startWithRetries(start)
            closedBy?.let { throw it } // lost while starting: report the link, not "busy"
            when (started) {
                GattStart.Accepted -> Unit
                GattStart.Busy -> throw TransportError.Gatt(op.label, BUSY)
                is GattStart.Refused -> throw TransportError.Gatt(op.label, started.code)
            }
            withTimeoutOrNull(timeout) { current.done.await() } ?: throw TransportError.Timeout(op.label)
        } finally {
            pending = null
        }
    }

    private suspend fun startWithRetries(start: () -> GattStart): GattStart {
        var result = start()
        for (backoff in busyBackoff) {
            if (result != GattStart.Busy) break
            closedBy?.let { throw it } // a dead link stays busy: don't wait for it
            delay(backoff)
            result = start()
        }
        return result
    }

    /** A callback of kind [op] arrived. It completes only a pending operation of the same kind. */
    fun complete(op: GattOp, status: Int) {
        val current = pending ?: return
        if (current.op == op) current.done.complete(status)
    }

    /** The link is gone: the pending operation fails, and so does every later one. */
    fun fail(error: Throwable) {
        closedBy = error
        pending?.done?.completeExceptionally(error)
    }

    companion object {
        /** The operation worked: `GATT_SUCCESS` on Android, no `NSError` on iOS. */
        const val SUCCESS = 0

        /** The platform gave no status code. */
        const val NO_STATUS = -1

        /** The stack stayed busy through every retry. */
        const val BUSY = -2
    }
}
