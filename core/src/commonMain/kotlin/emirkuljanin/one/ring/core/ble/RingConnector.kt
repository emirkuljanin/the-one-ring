package emirkuljanin.one.ring.core.ble

/**
 * How `:core` opens a link to the ring: through [transport], and only while holding the app-wide
 * [gate] (one link at a time). Sync, the connection test and (later) pairing all go through
 * [withRing], so none of them can open a second link while another one is open.
 */
class RingConnector(
    private val transport: RingTransport,
    private val gate: RingLinkGate = RingLinkGate(),
) {
    /**
     * Connects to [target], runs [block] on the ring, and always disconnects afterwards.
     * Returns null, without connecting, when another task holds the link.
     */
    suspend fun <T : Any> withRing(target: RingTarget, block: suspend (ConnectedRing) -> T): T? =
        gate.tryWithLink { transport.connect(target).use { ring -> block(ring) } }

    val isBusy: Boolean get() = gate.isBusy
}
