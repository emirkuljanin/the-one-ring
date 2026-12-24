package emirkuljanin.one.ring.core.ble

import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * How `:core` opens a link to the ring: through [transport], and only while holding the app-wide
 * [gate] (one link at a time). Sync, the connection test and pairing all go through
 * [withRing], so none of them can open a second link while another one is open.
 *
 * @param patientTries how often a patient [withRing] tries to connect in all (docs/product.md → Background sync).
 */
class RingConnector(
    private val transport: RingTransport,
    private val gate: RingLinkGate = RingLinkGate(),
    private val patientTries: Int = 1,
) {
    /**
     * Connects to [target], runs [block] on the ring, and always disconnects afterwards.
     * Returns null, without connecting, when another task holds the link.
     *
     * @param isPatient asked each time the ring didn't answer in time: true tries again, up to [patientTries].
     */
    suspend fun <T : Any> withRing(
        target: RingTarget,
        isPatient: suspend () -> Boolean = { false },
        block: suspend (ConnectedRing) -> T,
    ): T? = gate.tryWithLink { connect(target, isPatient).use { ring -> block(ring) } }

    /** Only silence is worth another try here: Bluetooth being off or a missing bond won't change by itself. */
    private suspend fun connect(target: RingTarget, isPatient: suspend () -> Boolean): ConnectedRing {
        repeat(patientTries - 1) {
            try {
                return transport.connect(target)
            } catch (e: TransportError.Timeout) {
                if (e.operation != TransportError.CONNECT || !isPatient()) throw e
            }
            delay(BETWEEN_TRIES)
        }
        return transport.connect(target)
    }

    val isBusy: Boolean get() = gate.isBusy

    private companion object {
        val BETWEEN_TRIES = 1.seconds
    }
}
