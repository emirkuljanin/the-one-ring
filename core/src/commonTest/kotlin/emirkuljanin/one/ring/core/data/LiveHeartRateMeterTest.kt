package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.HeartBeat
import emirkuljanin.one.ring.core.LiveReport
import emirkuljanin.one.ring.core.LiveSignal
import emirkuljanin.one.ring.core.Measurements
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.ConnectedRing
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingLinkGate
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.demo.DemoConnectedRing
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.PairedRingStore
import emirkuljanin.one.ring.core.settings.RingSettings
import emirkuljanin.one.ring.core.testing.FakeConnectedRing
import emirkuljanin.one.ring.core.testing.FakeKeyVault
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.core.testing.FakeRingTransport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class LiveHeartRateMeterTest {
    private val core = FakeRingCore()
    private val ring = FakeConnectedRing()
    private val transport = FakeRingTransport(ring)
    private val gate = RingLinkGate()
    private val paired = PairedRing(core.serial, ring.peripheralId, Instant.parse("2026-12-22T12:00:00Z"))
    private val store = FakePairedRingStore(paired)
    private val vault = FakeKeyVault(mapOf(core.serial to FakeRingCore.SYNTHETIC_KEY))
    private val signals = mutableListOf<LiveSignal>()

    private fun TestScope.meter(
        keyVault: KeyVault = vault,
        pairedRingStore: PairedRingStore = store,
        demo: Boolean = false,
    ) = DefaultLiveHeartRateMeter(
        ringCore = core,
        connector = RingConnector(transport, gate),
        keyVault = keyVault,
        pairedRingStore = pairedRingStore,
        isDemo = { demo },
        scope = backgroundScope,
    )

    private suspend fun LiveHeartRateMeter.run() = measure(untilStopped = { awaitCancellation() }, signals::add)

    private fun assertNothingWasSent() {
        assertTrue(transport.connectTargets.isEmpty())
        assertTrue(core.liveCalls.isEmpty())
    }

    @Test
    fun beatsComeFromTheLinkedRingAndNothingIsStored() = runTest {
        val expected = listOf(LiveSignal.Started, LiveSignal.Beat(HeartBeat(800)))
        core.onMeasureLive = { _, onSignal ->
            expected.forEach(onSignal)
            LiveReport(putBack = false)
        }

        assertEquals(LiveResult.Done(putBack = false), meter().run())

        assertEquals(expected, signals)
        assertEquals(listOf<ConnectedRing>(ring), core.liveCalls)
        assertEquals(true, core.lastLiveHadKey)
        assertEquals(listOf<RingTarget>(RingTarget.Remembered(paired.peripheralId)), transport.connectTargets)
        assertTrue(ring.closed)
        assertEquals(RingSettings(paired), store.read())
    }

    @Test
    fun stoppingWaitsUntilTheRingIsPutBack() = runTest {
        val stop = CompletableDeferred<Unit>()
        val putBack = CompletableDeferred<Unit>()
        core.onMeasureLive = { untilStopped, _ ->
            untilStopped()
            putBack.await()
            LiveReport(putBack = true)
        }
        val result = async { meter().measure(stop::await, signals::add) }
        runCurrent()
        stop.complete(Unit)
        runCurrent()
        assertFalse(result.isCompleted)
        assertFalse(ring.closed)

        putBack.complete(Unit)
        assertEquals(LiveResult.Done(putBack = true), result.await())
        assertTrue(ring.closed)
    }

    /** Leaving the screen cancels the caller. The ring must still be put back, over the same link. */
    @Test
    fun leavingStopsItWithoutBreakingTheLink() = runTest {
        var isPutBack = false
        core.onMeasureLive = { untilStopped, _ ->
            untilStopped()
            assertFalse(ring.closed)
            isPutBack = true
            LiveReport(putBack = true)
        }
        val screen = launch { meter().run() }
        runCurrent()
        assertFalse(isPutBack)

        screen.cancel()
        runCurrent()

        assertTrue(isPutBack)
        assertTrue(ring.closed)
    }

    /** A connection can take half a minute. Nobody should wait for one without a use, or find the ring busy. */
    @Test
    fun stoppingWhileConnectingFreesTheLink() = runTest {
        transport.connectTime = 30.seconds
        val stop = CompletableDeferred<Unit>()
        val stopped = async { meter().measure(stop::await, signals::add) }
        runCurrent()
        assertTrue(gate.isBusy)
        stop.complete(Unit)
        runCurrent()
        assertEquals(LiveResult.Done(putBack = true), stopped.await())
        assertFalse(gate.isBusy)

        val screen = launch { meter().run() }
        runCurrent()
        screen.cancel()
        runCurrent()
        assertFalse(gate.isBusy, "leaving the screen does the same")

        assertEquals(2, transport.connectTargets.size)
        assertTrue(core.liveCalls.isEmpty())
        assertTrue(signals.isEmpty())
    }

    /** The ring may still be in live mode then, so "Measurements on" from the last sync may be wrong. */
    @Test
    fun anUnconfirmedEndForgetsWhatTheRingMeasured() = runTest {
        val on = Measurements(heartRateOn = true, spo2On = true)
        suspend fun known(end: () -> LiveReport, isStarted: Boolean = true): Measurements? {
            store.saveMeasurements(paired.serial, on)
            core.onMeasureLive = { _, onSignal ->
                if (isStarted) onSignal(LiveSignal.Started)
                end()
            }
            meter().run()
            return store.read().measurements
        }
        val dropped = { throw RingError.Interrupted("link dropped") }

        assertNull(known({ LiveReport(putBack = false) }))
        assertNull(known(dropped))
        assertFalse(store.read().measurementsAsked, "so the card asks for a sync")
        assertEquals(on, known({ LiveReport(putBack = true) }))
        assertEquals(on, known(dropped, isStarted = false), "the ring was never told")
    }

    @Test
    fun demoDataConnectsToNothing() = runTest {
        core.onMeasureLive = { _, _ -> LiveReport(putBack = true) }

        assertEquals(LiveResult.Done(putBack = true), meter(FakeKeyVault(), FakePairedRingStore(), demo = true).run())

        assertEquals(listOf<ConnectedRing>(DemoConnectedRing), core.liveCalls)
        assertEquals(false, core.lastLiveHadKey)
        assertTrue(transport.connectTargets.isEmpty())
    }

    @Test
    fun withoutARingOrAReadableKeyNothingIsSent() = runTest {
        val unreadable = object : KeyVault by vault {
            override suspend fun load(serial: String): String? = throw RingError.Failed("unreadable")
        }

        assertEquals(LiveResult.NotAvailable, meter(pairedRingStore = FakePairedRingStore()).run())
        assertEquals(LiveResult.NoKey, meter(keyVault = FakeKeyVault()).run())
        assertEquals(LiveResult.NoKey, meter(keyVault = unreadable).run())
        assertNothingWasSent()
    }

    @Test
    fun aBusyLinkSendsNothing() = runTest {
        backgroundScope.launch { RingConnector(transport, gate).withRing(RingTarget.Nearby) { awaitCancellation() } }
        runCurrent()

        assertEquals(LiveResult.Busy, meter().run())
        assertTrue(core.liveCalls.isEmpty())
    }

    @Test
    fun problemsWithTheLinkAreResults() = runTest {
        core.onMeasureLive = { _, _ -> throw RingError.Interrupted("link dropped") }
        assertIs<RingError.Interrupted>(assertIs<LiveResult.Failed>(meter().run()).error)
        assertTrue(ring.closed)

        transport.connectError = TransportError.NotFound()
        assertIs<RingError.Transport>(assertIs<LiveResult.Failed>(meter().run()).error)
        assertEquals(1, core.liveCalls.size)
    }
}
