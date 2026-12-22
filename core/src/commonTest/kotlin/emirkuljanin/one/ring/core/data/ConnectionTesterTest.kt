package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingLinkGate
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.testing.FakeConnectedRing
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.core.testing.FakeRingTransport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class ConnectionTesterTest {
    private val core = FakeRingCore(serial = "FAKE00001234")
    private val ring = FakeConnectedRing()
    private val transport = FakeRingTransport(ring)
    private val paired = FakePairedRingStore()
    private val gate = RingLinkGate()
    private val tester = DefaultConnectionTester(core, RingConnector(transport, gate), paired)

    @Test
    fun anUnpairedPhoneScansAndReadsTheSerialRedacted() = runTest {
        val result = assertIs<ConnectionTestResult.Connected>(tester.run())

        assertEquals("…1234", result.serialTail)
        assertEquals(listOf<RingTarget>(RingTarget.Nearby), transport.connectTargets)
        assertTrue(ring.closed, "the test always disconnects")
    }

    @Test
    fun aPairedPhoneConnectsToItsOwnRing() = runTest {
        paired.save(
            PairedRing("FAKE00001234", "AA:BB:CC:DD:EE:FF", Instant.fromEpochSeconds(1)),
            keyNeedsBackup = false,
        )

        tester.run()

        assertEquals(listOf<RingTarget>(RingTarget.Remembered("AA:BB:CC:DD:EE:FF")), transport.connectTargets)
    }

    @Test
    fun aRingPairedElsewhereReportsTheBondInsteadOfThrowing() = runTest {
        transport.connectError = TransportError.BondRequired()

        val failed = assertIs<ConnectionTestResult.Failed>(tester.run())

        assertEquals(RingError.Transport.Kind.BondRequired, assertIs<RingError.Transport>(failed.error).kind)
    }

    @Test
    fun itRefusesWhileAnotherTaskHoldsTheLink() = runTest {
        val release = CompletableDeferred<Unit>()
        val sync = async { gate.tryWithLink { release.await() } }
        runCurrent()

        assertEquals(ConnectionTestResult.Busy, tester.run())
        assertTrue(transport.connectTargets.isEmpty(), "only one link at a time")
        release.complete(Unit)
        sync.await()
    }

    @Test
    fun aDroppedLinkIsReportedAsAnInterruption() = runTest {
        transport.connectError = TransportError.Gatt(TransportError.LINK, 19)

        val failed = assertIs<ConnectionTestResult.Failed>(tester.run())

        assertIs<RingError.Interrupted>(failed.error)
        assertFalse(failed.toPairedRing, "no ring is paired: the drop is expected")
    }

    @Test
    fun aFailureOnOurOwnRingSaysSo() = runTest {
        paired.save(
            PairedRing("FAKE00001234", "AA:BB:CC:DD:EE:FF", Instant.fromEpochSeconds(1)),
            keyNeedsBackup = false,
        )
        transport.connectError = TransportError.Gatt(TransportError.LINK, 19)

        val failed = assertIs<ConnectionTestResult.Failed>(tester.run())

        assertTrue(failed.toPairedRing)
    }

    @Test
    fun anUnexpectedErrorIsAResultNotACrash() = runTest {
        transport.connectError = IllegalStateException("BT Adapter is not turned ON")

        val failed = assertIs<ConnectionTestResult.Failed>(tester.run())

        assertIs<RingError.Internal>(failed.error)
        assertFalse(gate.isBusy, "the link is released after a failure")
    }
}
