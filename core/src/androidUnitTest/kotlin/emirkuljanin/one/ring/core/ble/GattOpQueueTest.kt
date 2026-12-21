package emirkuljanin.one.ring.core.ble

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** One GATT operation at a time, and callbacks only finish the operation they belong to. Plain JVM. */
@OptIn(ExperimentalCoroutinesApi::class)
class GattOpQueueTest {
    private val queue = GattOpQueue(timeout = 10.seconds, busyBackoff = listOf(50.milliseconds, 100.milliseconds))
    private val accepted: () -> GattStart = { GattStart.Accepted }

    @Test
    fun aCallbackCompletesItsOwnOperation() = runTest {
        val discover = async { queue.run(GattOp.Discover, start = accepted) }
        runCurrent()

        queue.complete(GattOp.Discover, 0)

        assertEquals(0, discover.await())
    }

    @Test
    fun aLateCallbackFromATimedOutOperationDoesNotFinishTheNextOne() = runTest {
        // The MTU request times out (that's allowed), then discovery starts...
        assertFailsWith<TransportError.Timeout> { queue.run(GattOp.Mtu, start = accepted) }
        val discover = async { queue.run(GattOp.Discover, start = accepted) }
        runCurrent()

        // ...and the late MTU answer arrives during discovery: it must be ignored.
        queue.complete(GattOp.Mtu, 0)
        runCurrent()
        assertFalse("discovery is still waiting for its own callback", discover.isCompleted)

        queue.complete(GattOp.Discover, 0)
        assertEquals(0, discover.await())
    }

    @Test
    fun aBusyStackIsRetriedWithBackoff() = runTest {
        var attempts = 0
        val write = async { queue.run(GattOp.Write) { if (++attempts >= 3) GattStart.Accepted else GattStart.Busy } }
        advanceTimeBy(200)
        runCurrent()

        queue.complete(GattOp.Write, 0)

        assertEquals(0, write.await())
        assertEquals(3, attempts)
    }

    @Test
    fun aStackThatStaysBusyFailsAfterTheRetries() = runTest {
        val error = assertFailsWith<TransportError.Gatt> { queue.run(GattOp.Write) { GattStart.Busy } }

        assertEquals(GattOpQueue.BUSY, error.status)
    }

    @Test
    fun aRefusalIsReportedWithAndroidsOwnCodeAndNotRetried() = runTest {
        var attempts = 0
        val error = assertFailsWith<TransportError.Gatt> {
            queue.run(GattOp.Write) {
                attempts++
                GattStart.Refused(NOT_CONNECTED)
            }
        }

        assertEquals(NOT_CONNECTED, error.status)
        assertEquals(1, attempts)
    }

    @Test
    fun aDroppedLinkFailsThePendingOperation() = runTest {
        val subscribe = async { runCatching { queue.run(GattOp.Subscribe, start = accepted) } }
        runCurrent()

        queue.fail(TransportError.Gatt(TransportError.LINK, 19))

        assertEquals(TransportError.LINK, (subscribe.await().exceptionOrNull() as TransportError.Gatt).operation)
    }

    @Test
    fun aLinkLostWhileStartingIsReportedAsTheLinkNotAsBusy() = runTest {
        // The drop arrives on a binder thread while the stack is refusing the start.
        val error = assertFailsWith<TransportError.Gatt> {
            queue.run(GattOp.Write) {
                queue.fail(TransportError.Gatt(TransportError.LINK, 8))
                GattStart.Busy
            }
        }

        assertEquals(TransportError.LINK, error.operation)
        assertEquals(0L, testScheduler.currentTime) // no timeout, no busy retries
    }

    @Test
    fun aLinkThatDroppedBetweenOperationsFailsTheNextOneAtOnce() = runTest {
        queue.fail(TransportError.Gatt(TransportError.LINK, 8))
        var started = false

        val error = assertFailsWith<TransportError.Gatt> {
            queue.run(GattOp.Discover) {
                started = true
                GattStart.Accepted
            }
        }

        assertEquals(TransportError.LINK, error.operation)
        assertFalse("nothing is sent on a dead link", started)
    }

    @Test
    fun anOperationCanWaitLongerThanTheDefault() = runTest {
        val subscribe = async { queue.run(GattOp.Subscribe, timeout = 60.seconds, start = accepted) }
        advanceTimeBy(30.seconds)
        runCurrent()
        assertFalse("still waiting while the user reads the pairing dialog", subscribe.isCompleted)

        queue.complete(GattOp.Subscribe, 0)

        assertEquals(0, subscribe.await())
    }

    private companion object {
        /** `BluetoothStatusCodes.ERROR_DEVICE_NOT_CONNECTED`. */
        const val NOT_CONNECTED = 4
    }
}
