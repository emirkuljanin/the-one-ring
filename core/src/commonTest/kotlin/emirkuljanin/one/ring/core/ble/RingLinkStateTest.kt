package emirkuljanin.one.ring.core.ble

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.seconds

/** The part of a ring link that both platforms share, driven the way their callbacks drive it. */
@OptIn(ExperimentalCoroutinesApi::class)
class RingLinkStateTest {
    private val state = RingLinkState()
    private val dropped = TransportError.Gatt(TransportError.LINK, 8)

    @Test
    fun waitingForTheConnectionEndsWhenItArrives() = runTest {
        val waiting = async { state.awaitConnected(15.seconds) }
        runCurrent()

        state.onConnected()

        waiting.await()
    }

    @Test
    fun aRingThatNeverAnswersTimesOut() = runTest {
        val error = assertFailsWith<TransportError.Timeout> { state.awaitConnected(15.seconds) }

        assertEquals("connect", error.operation)
        assertEquals(15_000L, testScheduler.currentTime)
    }

    @Test
    fun theFirstConnectFailureWins() = runTest {
        // Android reports 133 as "retryable" first, then the same callback reports the lost link.
        state.onConnectFailed(IllegalStateException("retryable"))
        state.onLost(dropped)

        assertFailsWith<IllegalStateException> { state.awaitConnected(15.seconds) }
    }

    /** Android reports a failed connection as a disconnect, with one of many codes. */
    @Test
    fun aLinkLostBeforeItCameUpIsAFailedConnection() = runTest {
        state.onLost(dropped)

        val error = assertFailsWith<TransportError.Gatt> { state.awaitConnected(15.seconds) }

        assertEquals(TransportError.CONNECT, error.operation)
        assertEquals(dropped.status, error.status)
    }

    @Test
    fun otherProblemsBeforeTheLinkCameUpStayWhatTheyAre() = runTest {
        state.onLost(TransportError.BluetoothOff())

        assertFailsWith<TransportError.BluetoothOff> { state.awaitConnected(15.seconds) }
    }

    @Test
    fun framesArriveInOrderAndEndNormallyWhenWeClose() = runTest {
        state.onFrame(byteArrayOf(1))
        state.onFrame(byteArrayOf(2, 3))
        state.close()
        state.onLost(dropped) // the platform confirms our own disconnect: not an error

        val frames = state.frames.toList()

        assertEquals(2, frames.size)
        assertContentEquals(byteArrayOf(1), frames[0])
        assertContentEquals(byteArrayOf(2, 3), frames[1])
    }

    @Test
    fun aDroppedLinkFailsTheFramesAndTheRunningOperation() = runTest {
        state.onConnected()
        val frames = async { runCatching { state.frames.toList() } }
        val write = async { runCatching { state.ops.run(GattOp.Write) { GattStart.Accepted } } }
        runCurrent()

        state.onLost(dropped)

        assertEquals(TransportError.LINK, (frames.await().exceptionOrNull() as TransportError.Gatt).operation)
        assertEquals(TransportError.LINK, (write.await().exceptionOrNull() as TransportError.Gatt).operation)
    }

    @Test
    fun nothingRunsOnAClosedLink() = runTest {
        state.close()

        assertFailsWith<TransportError.Gatt> { state.ops.run(GattOp.Write) { GattStart.Accepted } }
    }
}
