package emirkuljanin.one.ring.core.ble

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile
import kotlin.time.Duration

/**
 * What every ring link has to track, whatever the platform: is it connected, which operation is
 * running ([ops]), and which frames arrived. The platform's callbacks report events here from
 * their own thread, and everything below is a thread-safe hand-off to the coroutine side.
 *
 * [frames] ends when the link does: normally after [close], with the error when the link drops.
 * `RingSessionAdapter` then stops the Rust session at once.
 */
internal class RingLinkState(val ops: GattOpQueue = GattOpQueue()) {
    private val connected = CompletableDeferred<Unit>()
    private val inbound = Channel<ByteArray>(Channel.UNLIMITED) // frames must never drop

    @Volatile private var closing = false

    val frames: Flow<ByteArray> = inbound.receiveAsFlow()

    suspend fun awaitConnected(timeout: Duration) {
        withTimeoutOrNull(timeout) { connected.await() } ?: throw TransportError.Timeout(TransportError.CONNECT)
    }

    fun onConnected() {
        connected.complete(Unit)
    }

    fun onConnectFailed(error: Throwable) {
        connected.completeExceptionally(error)
    }

    fun onFrame(frame: ByteArray) {
        inbound.trySend(frame)
    }

    /** The link is gone. After [close] that's expected; otherwise everything waiting fails with [error]. */
    fun onLost(error: Throwable) {
        connected.completeExceptionally(error.beforeConnecting()) // no-op once connected
        ops.fail(error)
        if (closing) inbound.close() else inbound.close(error)
    }

    /** A link that never came up can't have dropped: the ring wasn't reached. */
    private fun Throwable.beforeConnecting(): Throwable =
        if (this is TransportError.Gatt && operation == TransportError.LINK) {
            TransportError.Gatt(TransportError.CONNECT, status)
        } else {
            this
        }

    /** We're closing the link ourselves. */
    fun close() {
        closing = true
        ops.fail(TransportError.Gatt(TransportError.LINK, GattOpQueue.NO_STATUS))
        inbound.close()
    }
}
