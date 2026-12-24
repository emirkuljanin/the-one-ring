package emirkuljanin.one.ring.core.ble

import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * How `:core` opens a link to the ring: through [transport], and only while holding the app-wide
 * [gate] (one link at a time). Sync, the connection test and pairing all go through
 * [withRing], so none of them can open a second link while another one is open.
 *
 * @param patience how long a patient [withRing] goes on starting new tries (docs/product.md → Background sync).
 * @param timeSource measures [patience]; tests pass virtual time.
 */
class RingConnector(
    private val transport: RingTransport,
    private val gate: RingLinkGate = RingLinkGate(),
    private val patience: Duration = Duration.ZERO,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    /**
     * Connects to [target], runs [block] on the ring, and always disconnects afterwards.
     * Returns null, without connecting, when another task holds the link.
     *
     * @param isPatient asked each time a try didn't reach the ring: true tries again, within [patience].
     */
    suspend fun <T : Any> withRing(
        target: RingTarget,
        isPatient: suspend () -> Boolean = { false },
        block: suspend (ConnectedRing) -> T,
    ): T? = gate.tryWithLink { connect(target, isPatient).use { ring -> block(ring) } }

    private suspend fun connect(target: RingTarget, isPatient: suspend () -> Boolean): ConnectedRing {
        val start = timeSource.markNow()
        while (true) {
            try {
                return transport.connect(target)
            } catch (e: TransportError) {
                val hasTime = start.elapsedNow() + BETWEEN_TRIES < patience
                if (!e.canPassSoon() || !hasTime || !isPatient()) throw e
            }
            delay(BETWEEN_TRIES)
        }
    }

    /** No answer, or a failed connection. Bluetooth being off or a missing bond won't change by itself. */
    private fun TransportError.canPassSoon(): Boolean = when (this) {
        is TransportError.Timeout -> operation == TransportError.CONNECT
        is TransportError.Gatt -> operation == TransportError.CONNECT
        else -> false
    }

    val isBusy: Boolean get() = gate.isBusy

    private companion object {
        val BETWEEN_TRIES = 3.seconds
    }
}
