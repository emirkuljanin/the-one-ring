package emirkuljanin.one.ring.core.ble

import emirkuljanin.one.ring.core.testing.FakeConnectedRing
import emirkuljanin.one.ring.core.testing.FakeRingTransport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class RingConnectorTest {
    private val ring = FakeConnectedRing()
    private val transport = FakeRingTransport(ring)
    private val silence = TransportError.Timeout(TransportError.CONNECT)

    /** As on Android: 2 minutes, with 15 s for the ring to answer each try. */
    private fun TestScope.patientConnector(): RingConnector {
        transport.connectTime = 15.seconds
        return RingConnector(transport, patience = 2.minutes, timeSource = testScheduler.timeSource)
    }

    @Test
    fun aPatientCallerTriesAgainUntilTheRingAnswers() = runTest {
        val connector = patientConnector()
        transport.connectError = silence
        val answer = async { connector.withRing(RingTarget.Nearby, isPatient = { true }) { it } }
        advanceTimeBy(34.seconds) // two tries of 15 s, and into the pause after them

        assertTrue(connector.isBusy, "nobody else gets the ring between two tries")
        assertNull(connector.withRing(RingTarget.Nearby) { it })
        transport.connectError = null

        assertSame(ring, answer.await())
        assertEquals(3, transport.connectTargets.size)
        assertTrue(ring.closed)
    }

    @Test
    fun itGivesUpAfterTwoMinutes() = runTest {
        val connector = patientConnector()
        transport.connectError = silence

        val error = assertFailsWith<TransportError.Timeout> {
            connector.withRing(RingTarget.Nearby, isPatient = { true }) { it }
        }

        assertSame(silence, error)
        assertEquals(7, transport.connectTargets.size)
        assertEquals(123, currentTime / 1000)
        assertEquals(false, connector.isBusy)
    }

    /** Android can also report a failed connection, at once: that must not use up the tries early. */
    @Test
    fun failedConnectionsGetTheSameTwoMinutes() = runTest {
        val connector = patientConnector()
        val failed = TransportError.Gatt(TransportError.CONNECT, status = 133)
        transport.connectTime = 1.seconds
        transport.connectError = failed

        val error = assertFailsWith<TransportError.Gatt> {
            connector.withRing(RingTarget.Nearby, isPatient = { true }) { it }
        }

        assertSame(failed, error)
        assertEquals(30, transport.connectTargets.size)
        assertEquals(117, currentTime / 1000)
    }

    @Test
    fun aCallerWhoIsNoLongerPatientGetsTheAnswerAtOnce() = runTest {
        val connector = patientConnector()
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

        assertFailsWith<TransportError.Timeout> { patientConnector().withRing(RingTarget.Nearby) { it } }
        assertEquals(1, transport.connectTargets.size)

        // The default, as on the iPhone.
        assertFailsWith<TransportError.Timeout> {
            RingConnector(transport).withRing(RingTarget.Nearby, isPatient = { true }) { it }
        }
        assertEquals(2, transport.connectTargets.size)
    }

    @Test
    fun onlyAConnectionThatFailedIsWorthAnotherTry() = runTest {
        val connector = patientConnector()
        val others = listOf(
            TransportError.BluetoothOff(),
            TransportError.PermissionMissing(),
            TransportError.BondRequired(),
            TransportError.Timeout("discover"),
            TransportError.Gatt("discover", status = 133),
            TransportError.Gatt(TransportError.LINK, status = 8),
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
        val connector = patientConnector()
        assertFailsWith<TransportError.Timeout> {
            connector.withRing<Unit>(RingTarget.Nearby, isPatient = { true }) { throw silence }
        }

        assertEquals(1, transport.connectTargets.size)
    }
}
