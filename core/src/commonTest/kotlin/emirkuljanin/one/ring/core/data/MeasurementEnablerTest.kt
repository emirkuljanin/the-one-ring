package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.Measurements
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingLinkGate
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.PairedRingStore
import emirkuljanin.one.ring.core.testing.FakeConnectedRing
import emirkuljanin.one.ring.core.testing.FakeKeyVault
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.core.testing.FakeRingTransport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class MeasurementEnablerTest {
    private val now = Instant.parse("2026-12-23T12:00:00Z")
    private val core = FakeRingCore()
    private val ring = FakeConnectedRing()
    private val transport = FakeRingTransport(ring)
    private val gate = RingLinkGate()
    private val paired = PairedRing(core.serial, ring.peripheralId, Instant.parse("2026-12-22T12:00:00Z"))
    private val store = FakePairedRingStore(paired)
    private val vault = FakeKeyVault(mapOf(core.serial to FakeRingCore.SYNTHETIC_KEY))
    private val on = Measurements(heartRateOn = true, spo2On = true)

    private fun TestScope.enabler(
        keyVault: KeyVault = vault,
        pairedRingStore: PairedRingStore = store,
        demo: Boolean = false,
    ) = DefaultMeasurementEnabler(
        realCore = core,
        connector = RingConnector(transport, gate),
        keyVault = keyVault,
        pairedRingStore = pairedRingStore,
        isDemo = { demo },
        clock = object : Clock {
            override fun now(): Instant = now
        },
        scope = backgroundScope,
    )

    private fun assertNothingWasSent() {
        assertTrue(transport.connectTargets.isEmpty())
        assertTrue(core.enableCalls.isEmpty())
        assertNull(store.settings.value.measurementsEnabledAt)
    }

    @Test
    fun switchesOnTheLinkedRingAndRecordsWhen() = runTest {
        assertEquals(EnableResult.Done(on), enabler().enable())

        assertSame(ring, core.enableCalls.single())
        assertEquals(true, core.lastEnableHadKey)
        assertEquals(listOf<RingTarget>(RingTarget.Remembered(paired.peripheralId)), transport.connectTargets)
        assertTrue(ring.closed)
        assertEquals(on, store.read().measurements)
        assertEquals(now, store.read().measurementsEnabledAt)
    }

    @Test
    fun whatTheRingRefusedIsStoredAsOff() = runTest {
        val partly = Measurements(heartRateOn = true, spo2On = false)
        core.onEnable = { partly }

        assertEquals(EnableResult.Done(partly), enabler().enable())
        assertEquals(partly, store.read().measurements)
    }

    @Test
    fun demoModeAndAPhoneWithoutARingSendNothing() = runTest {
        assertEquals(EnableResult.NotAvailable, enabler(demo = true).enable())
        assertEquals(EnableResult.NotAvailable, enabler(pairedRingStore = FakePairedRingStore()).enable())
        assertNothingWasSent()
    }

    @Test
    fun withoutAReadableKeyNothingIsSent() = runTest {
        val unreadable = object : KeyVault by vault {
            override suspend fun load(serial: String): String? = throw RingError.Failed("unreadable")
        }

        assertEquals(EnableResult.NoKey, enabler(keyVault = FakeKeyVault()).enable())
        assertEquals(EnableResult.NoKey, enabler(keyVault = unreadable).enable())
        assertNothingWasSent()
    }

    /** The vault says Interrupted when the Keystore is silent. That must not read as a dropped link. */
    @Test
    fun aSilentKeyStorageIsThePhonesProblem() = runTest {
        val silent = object : KeyVault by vault {
            override suspend fun load(serial: String): String? = throw RingError.Interrupted("keystore")
        }

        assertIs<RingError.Internal>(assertIs<EnableResult.Failed>(enabler(keyVault = silent).enable()).error)
        assertNothingWasSent()
    }

    @Test
    fun aBusyLinkSendsNothing() = runTest {
        val done = CompletableDeferred<Unit>()
        backgroundScope.launch { RingConnector(transport, gate).withRing(RingTarget.Nearby) { done.await() } }
        runCurrent()

        assertEquals(EnableResult.Busy, enabler().enable())
        assertTrue(core.enableCalls.isEmpty())
        done.complete(Unit)
    }

    @Test
    fun failuresBecomeResultsAndRecordNothing() = runTest {
        core.onEnable = { throw RingError.Interrupted("link dropped") }
        assertIs<RingError.Interrupted>(assertIs<EnableResult.Failed>(enabler().enable()).error)
        assertTrue(ring.closed)

        transport.connectError = TransportError.NotFound()
        assertIs<RingError.Transport>(assertIs<EnableResult.Failed>(enabler().enable()).error)

        assertNull(store.read().measurements)
        assertNull(store.read().measurementsEnabledAt)
    }

    @Test
    fun aResultThatCannotBeSavedStillCounts() = runTest {
        val full = object : PairedRingStore by store {
            override suspend fun saveMeasurements(
                serial: String,
                measurements: Measurements,
                enabledAt: Instant?,
            ): Unit = throw RingError.Internal("disk full")
        }

        assertEquals(EnableResult.Done(on), enabler(pairedRingStore = full).enable())
    }

    @Test
    fun itFinishesWhenTheScreenIsLeft() = runTest {
        val answer = CompletableDeferred<Measurements>()
        core.onEnable = { answer.await() }
        val screen = launch { enabler().enable() }
        runCurrent()

        screen.cancel()
        answer.complete(on)
        runCurrent()

        assertEquals(on, store.read().measurements)
        assertEquals(now, store.read().measurementsEnabledAt)
    }
}
