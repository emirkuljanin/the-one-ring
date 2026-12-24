package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.ble.ConnectedRing
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.ble.RingTransport
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlin.time.Duration

/** Test double for [RingTransport]: hands out [ring], or throws [connectError], after [connectTime]. */
class FakeRingTransport(
    var ring: FakeConnectedRing = FakeConnectedRing(),
    var connectError: Exception? = null,
    var connectTime: Duration = Duration.ZERO,
) : RingTransport {
    val connectTargets = mutableListOf<RingTarget>()

    override suspend fun connect(target: RingTarget): ConnectedRing {
        connectTargets += target
        delay(connectTime)
        connectError?.let { throw it }
        return ring
    }
}

/** Test double for [ConnectedRing]: replays scripted [inbound] frames and records writes. */
class FakeConnectedRing(
    override val peripheralId: String = "00:11:22:33:44:55",
    private val inbound: List<ByteArray> = emptyList(),
) : ConnectedRing {
    val written = mutableListOf<ByteArray>()
    var closed = false
        private set

    override val frames: Flow<ByteArray> get() = inbound.asFlow()

    override suspend fun write(frame: ByteArray) {
        written += frame
    }

    override fun close() {
        closed = true
    }
}
