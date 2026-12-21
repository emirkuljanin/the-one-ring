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

    @Test
    fun aCallbackCompletesItsOwnOperation() = runTest {
        val discover = async { queue.run(GattOp.Discover) { true } }
        runCurrent()

        queue.complete(GattOp.Discover, 0)

        assertEquals(0, discover.await())
    }

    @Test
    fun aLateCallbackFromATimedOutOperationDoesNotFinishTheNextOne() = runTest {
        // The MTU request times out (that's allowed), then discovery starts...
        assertFailsWith<TransportError.Timeout> { queue.run(GattOp.Mtu) { true } }
        val discover = async { queue.run(GattOp.Discover) { true } }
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
        val write = async { queue.run(GattOp.Write) { ++attempts >= 3 } }
        advanceTimeBy(200)
        runCurrent()

        queue.complete(GattOp.Write, 0)

        assertEquals(0, write.await())
        assertEquals(3, attempts)
    }

    @Test
    fun aRequestAndroidNeverAcceptsFailsAfterTheRetries() = runTest {
        val error = assertFailsWith<TransportError.Gatt> { queue.run(GattOp.Write) { false } }

        assertEquals(GattOpQueue.NOT_STARTED, error.status)
    }

    @Test
    fun aDroppedLinkFailsThePendingOperation() = runTest {
        val subscribe = async { runCatching { queue.run(GattOp.Subscribe) { true } } }
        runCurrent()

        queue.fail(TransportError.Gatt(TransportError.LINK, 19))

        assertEquals(TransportError.LINK, (subscribe.await().exceptionOrNull() as TransportError.Gatt).operation)
    }
}
