package emirkuljanin.one.ring.core.ffi

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.ConnectedRing
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.ble.toRingError
import emirkuljanin.one.ring.core.ffi.bindings.BleWriter
import emirkuljanin.one.ring.core.ffi.bindings.InternalException
import emirkuljanin.one.ring.core.ffi.bindings.RingSession
import emirkuljanin.one.ring.core.ffi.bindings.SyncException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * Runs one Rust [RingSession] over a platform [ConnectedRing] (architecture skill → Ring sessions):
 * - every notification from `ring.frames` goes to `session.pushFrame`
 * - every frame Rust writes goes through a single-consumer channel to `ring.write`, so writes
 *   stay serialized and the Rust worker thread never blocks on BLE
 * - binding errors become [RingError]; the session is cancelled and closed in `finally`
 *
 * If the link fails (a [TransportError] from `ring.write` or `ring.frames`), the whole session
 * scope is cancelled and the error is rethrown through `TransportError.toRingError()` (a dropped link
 * becomes [RingError.Interrupted]).
 */
@Suppress("TooGenericExceptionCaught") // maps the known error types, rethrows everything else unchanged
internal suspend fun <T> runRingSession(ring: ConnectedRing, block: suspend (RingSession) -> T): T {
    val writes = Channel<ByteArray>(Channel.UNLIMITED)
    val session = RingSession(
        object : BleWriter {
            // Called from Rust worker threads: never block here.
            override fun write(data: ByteArray) {
                writes.trySend(data)
            }
        },
    )
    return try {
        coroutineScope {
            // UNDISPATCHED: subscribe to frames before Rust sends its first request. If the link closes
            // (frames completes), stop Rust at once instead of waiting for its reply timeouts.
            launch(start = CoroutineStart.UNDISPATCHED) {
                ring.frames.collect { session.pushFrame(it) }
                session.cancel("link closed")
            }
            launch { for (frame in writes) ring.write(frame) }
            val result = block(session)
            coroutineContext.cancelChildren()
            result
        }
    } catch (e: Exception) {
        throw e.toSessionError()
    } finally {
        session.cancel("session ended")
        writes.close()
        session.close()
    }
}

/**
 * Binding and transport errors → [RingError], so no binding type leaves `ffi`. Anything else
 * (including cancellation) passes through unchanged.
 */
private fun Exception.toSessionError(): Exception = when (this) {
    is SyncException -> toRingError()

    is TransportError -> toRingError()

    // A panic inside Rust. A fixed message: the panic text could contain anything.
    is InternalException -> RingError.Internal()

    else -> this
}

/** Binding error → our error. Messages from Rust never contain the key (enforced in ring-bridge). */
internal fun SyncException.toRingError(): RingError = when (this) {
    is SyncException.Failed -> RingError.Failed(v1)

    is SyncException.Storage -> RingError.Storage(
        message = "storage $operation failed: $detail",
        retryable = retryable,
        checkpoint = checkpoint.toLong(),
    )

    is SyncException.Interrupted -> RingError.Interrupted(reason)

    is SyncException.KeyRejected -> RingError.KeyRejected
}
