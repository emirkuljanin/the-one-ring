package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.testing.FakeConnectedRing
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.core.testing.FakeRingTransport
import emirkuljanin.one.ring.core.testing.FakeSyncCoordinator
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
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
    private val sync = FakeSyncCoordinator()
    private val tester = DefaultConnectionTester(core, transport, paired, sync)

    @Test
    fun anUnpairedPhoneScansAndReadsTheSerialRedacted() = runTest {
        val result = assertIs<ConnectionTestResult.Connected>(tester.run())

        assertEquals("…1234", result.serialTail)
        assertEquals(listOf<RingTarget>(RingTarget.Nearby), transport.connectTargets)
        assertTrue(ring.closed, "the test always disconnects")
    }

    @Test
    fun aPairedPhoneConnectsToItsOwnRing() = runTest {
        paired.save(PairedRing("FAKE00001234", "AA:BB:CC:DD:EE:FF", Instant.fromEpochSeconds(1)))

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
    fun itWaitsForARunningSync() = runTest {
        sync.mutableState.value = SyncState(isSyncing = true)

        assertEquals(ConnectionTestResult.Busy, tester.run())
        assertTrue(transport.connectTargets.isEmpty(), "only one link at a time")
    }
}
