package emirkuljanin.one.ring.core.ble

import emirkuljanin.one.ring.core.testing.FakeConnectedRing
import emirkuljanin.one.ring.core.testing.FakeRingTransport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class RingConnectorTest {
    private val ring = FakeConnectedRing()
    private val transport = FakeRingTransport(ring)
    private val connector = RingConnector(transport, patientTries = 4)
    private val silence = TransportError.Timeout(TransportError.CONNECT)

    @Test
    fun aPatientCallerTriesAgainUntilTheRingAnswers() = runTest {
        transport.connectError = silence
        val answer = async { connector.withRing(RingTarget.Nearby, isPatient = { true }) { it } }
        advanceTimeBy(1500.milliseconds) // two tries, a second apart

        assertTrue(connector.isBusy, "nobody else gets the ring between two tries")
        assertNull(connector.withRing(RingTarget.Nearby) { it })
        transport.connectError = null

        assertSame(ring, answer.await())
        assertEquals(3, transport.connectTargets.size)
        assertTrue(ring.closed)
    }

    @Test
    fun itGivesUpAfterTheLastTry() = runTest {
        transport.connectError = silence

        val error = assertFailsWith<TransportError.Timeout> {
            connector.withRing(RingTarget.Nearby, isPatient = { true }) { it }
        }

        assertSame(silence, error)
        assertEquals(4, transport.connectTargets.size)
        assertEquals(false, connector.isBusy)
    }

    @Test
    fun aCallerWhoIsNoLongerPatientGetsTheAnswerAtOnce() = runTest {
        transport.connectError = silence
        var asked = 0

        assertFailsWith<TransportError.Timeout> {
            connector.withRing(RingTarget.Nearby, isPatient = { ++asked < 2 }) { it }
        }

        assertEquals(2, transport.connectTargets.size)
    }

    @Test
    fun withoutPatienceThereIsOneTry() = runTest {
        transport.connectError = silence

        assertFailsWith<TransportError.Timeout> { connector.withRing(RingTarget.Nearby) { it } }

        assertEquals(1, transport.connectTargets.size)
    }

    @Test
    fun onlySilenceIsWorthAnotherTry() = runTest {
        val others = listOf(
            TransportError.BluetoothOff(),
            TransportError.PermissionMissing(),
            TransportError.BondRequired(),
            TransportError.Timeout("discover"),
        )
        others.forEach { other ->
            transport.connectTargets.clear()
            transport.connectError = other

            val error = assertFailsWith<TransportError> {
                connector.withRing(RingTarget.Nearby, isPatient = { true }) { it }
            }

            assertSame(other, error)
            assertEquals(1, transport.connectTargets.size, "one try after: $other")
        }
    }

    /** The ring answered: whatever happens next is up to the sync, which can go on where it stopped. */
    @Test
    fun aProblemAfterConnectingIsNotTriedAgain() = runTest {
        assertFailsWith<TransportError.Timeout> {
            connector.withRing<Unit>(RingTarget.Nearby, isPatient = { true }) { throw silence }
        }

        assertEquals(1, transport.connectTargets.size)
    }
}
