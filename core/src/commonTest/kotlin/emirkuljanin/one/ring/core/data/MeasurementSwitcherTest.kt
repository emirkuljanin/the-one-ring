package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.Measurements
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.SwitchReport
import emirkuljanin.one.ring.core.ble.ConnectedRing
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingLinkGate
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.MeasurementSwitch
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.PairedRingStore
import emirkuljanin.one.ring.core.settings.RingSettings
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
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class MeasurementSwitcherTest {
    private val now = Instant.parse("2026-12-23T12:00:00Z")
    private val core = FakeRingCore()
    private val ring = FakeConnectedRing()
    private val transport = FakeRingTransport(ring)
    private val gate = RingLinkGate()
    private val paired = PairedRing(core.serial, ring.peripheralId, Instant.parse("2026-12-22T12:00:00Z"))
    private val store = FakePairedRingStore(paired)
    private val vault = FakeKeyVault(mapOf(core.serial to FakeRingCore.SYNTHETIC_KEY))
    private val on = Measurements(heartRateOn = true, spo2On = true)
    private val off = Measurements(heartRateOn = false, spo2On = false)
    private val attempt = MeasurementSwitch(on = true, at = now)
    private val confirmed = MeasurementSwitch(on = true, at = now, confirmed = true)

    private fun TestScope.switcher(
        keyVault: KeyVault = vault,
        pairedRingStore: PairedRingStore = store,
        demo: Boolean = false,
    ) = DefaultMeasurementSwitcher(
        realCore = core,
        ringSwitch = RingSwitch(
            connector = RingConnector(transport, gate),
            keyVault = keyVault,
            pairedRingStore = pairedRingStore,
            isDemo = { demo },
            clock = object : Clock {
                override fun now(): Instant = now
            },
            scope = backgroundScope,
        ),
    )

    private fun assertNothingWasSent() {
        assertTrue(transport.connectTargets.isEmpty())
        assertTrue(core.switchCalls.isEmpty())
        assertNull(store.settings.value.lastSwitch)
    }

    @Test
    fun switchesOnTheLinkedRingAndRecordsWhen() = runTest {
        assertEquals(SwitchResult.Done(on), switcher().switchTo(on = true))

        assertEquals(listOf<Pair<ConnectedRing, Boolean>>(ring to true), core.switchCalls)
        assertEquals(true, core.lastSwitchHadKey)
        assertEquals(listOf<RingTarget>(RingTarget.Remembered(paired.peripheralId)), transport.connectTargets)
        assertTrue(ring.closed)
        assertEquals(on, store.read().measurements)
        assertEquals(confirmed, store.read().lastSwitch)
    }

    @Test
    fun switchesOffAndRecordsThatToo() = runTest {
        switcher().switchTo(on = true)

        assertEquals(SwitchResult.Done(off), switcher().switchTo(on = false))

        assertEquals(listOf(true, false), core.switchCalls.map { it.second })
        assertEquals(off, store.read().measurements)
        assertEquals(confirmed.copy(on = false), store.read().lastSwitch)
    }

    @Test
    fun whatTheRingRefusedIsStoredAsOff() = runTest {
        val partly = Measurements(heartRateOn = true, spo2On = false)
        core.onSwitch = { SwitchReport(partly, changed = true) }

        assertEquals(SwitchResult.Done(partly), switcher().switchTo(on = true))
        assertEquals(partly, store.read().measurements)
        assertEquals(confirmed, store.read().lastSwitch)
    }

    /** They were on already (the other phone did it), or the ring refused: this phone mustn't claim it. */
    @Test
    fun aRunThatChangedNothingIsOnlyAnAttempt() = runTest {
        for (measurements in listOf(on, off)) {
            core.onSwitch = { SwitchReport(measurements, changed = false) }

            assertEquals(SwitchResult.Done(measurements), switcher().switchTo(on = true))
            assertEquals(measurements, store.read().measurements)
            assertEquals(attempt, store.read().lastSwitch)
        }
    }

    @Test
    fun demoModeAndAPhoneWithoutARingSendNothing() = runTest {
        assertEquals(SwitchResult.NotAvailable, switcher(demo = true).switchTo(on = true))
        assertEquals(SwitchResult.NotAvailable, switcher(pairedRingStore = FakePairedRingStore()).switchTo(on = true))
        assertNothingWasSent()
    }

    @Test
    fun withoutAReadableKeyNothingIsSent() = runTest {
        val unreadable = object : KeyVault by vault {
            override suspend fun load(serial: String): String? = throw RingError.Failed("unreadable")
        }

        assertEquals(SwitchResult.NoKey, switcher(keyVault = FakeKeyVault()).switchTo(on = true))
        assertEquals(SwitchResult.NoKey, switcher(keyVault = unreadable).switchTo(on = true))
        assertNothingWasSent()
    }

    /** The vault says Interrupted when the Keystore is silent. That must not read as a dropped link. */
    @Test
    fun aSilentKeyStorageIsThePhonesProblem() = runTest {
        val silent = object : KeyVault by vault {
            override suspend fun load(serial: String): String? = throw RingError.Interrupted("keystore")
        }

        assertIs<RingError.Internal>(
            assertIs<SwitchResult.Failed>(switcher(keyVault = silent).switchTo(on = true)).error,
        )
        assertNothingWasSent()
    }

    @Test
    fun aBusyLinkSendsNothing() = runTest {
        val done = CompletableDeferred<Unit>()
        backgroundScope.launch { RingConnector(transport, gate).withRing(RingTarget.Nearby) { done.await() } }
        runCurrent()

        assertEquals(SwitchResult.Busy, switcher().switchTo(on = true))
        assertTrue(core.switchCalls.isEmpty())
        done.complete(Unit)
    }

    @Test
    fun aRingThatIsNotFoundLeavesNoRecord() = runTest {
        transport.connectError = TransportError.NotFound()

        assertIs<RingError.Transport>(assertIs<SwitchResult.Failed>(switcher().switchTo(on = true)).error)
        assertTrue(core.switchCalls.isEmpty())
        assertNull(store.read().lastSwitch)
    }

    /** The command may have reached the ring, so the attempt is on record before it's sent. */
    @Test
    fun aDroppedLinkLeavesTheAttemptOnRecord() = runTest {
        core.onSwitch = {
            assertEquals(attempt, store.read().lastSwitch)
            throw RingError.Interrupted("link dropped")
        }

        assertIs<RingError.Interrupted>(assertIs<SwitchResult.Failed>(switcher().switchTo(on = true)).error)
        assertTrue(ring.closed)
        assertEquals(attempt, store.read().lastSwitch)
        assertNull(store.read().measurements)
    }

    @Test
    fun withoutARecordNothingIsSent() = runTest {
        val full = object : PairedRingStore by store {
            override suspend fun saveSwitchAttempt(serial: String, on: Boolean, at: Instant): Boolean =
                throw RingError.Internal("disk full")
        }

        assertIs<RingError.Internal>(
            assertIs<SwitchResult.Failed>(switcher(pairedRingStore = full).switchTo(on = true)).error,
        )
        assertTrue(core.switchCalls.isEmpty())
        assertTrue(ring.closed)
    }

    /** Importing another ring's key doesn't wait for the link, so it can happen while this one connects. */
    @Test
    fun anotherRingLinkedMeanwhileStopsIt() = runTest {
        val other = PairedRing("FAKE99999999", "00:11:22:33:44:99", now)
        val switching = object : PairedRingStore by store {
            override suspend fun read() = store.read().also { store.save(other, keyNeedsBackup = false) }
        }

        assertIs<RingError.Internal>(
            assertIs<SwitchResult.Failed>(switcher(pairedRingStore = switching).switchTo(on = true)).error,
        )
        assertTrue(core.switchCalls.isEmpty())
        assertEquals(RingSettings(other), store.read())
        assertTrue(ring.closed)
    }

    @Test
    fun aResultThatCannotBeSavedStillCounts() = runTest {
        val full = object : PairedRingStore by store {
            override suspend fun saveMeasurements(
                serial: String,
                measurements: Measurements?,
                confirmsSwitch: Boolean,
            ): Unit = throw RingError.Internal("disk full")
        }

        assertEquals(SwitchResult.Done(on), switcher(pairedRingStore = full).switchTo(on = true))
    }

    @Test
    fun itFinishesWhenTheScreenIsLeft() = runTest {
        val answer = CompletableDeferred<SwitchReport>()
        core.onSwitch = { answer.await() }
        val screen = launch { switcher().switchTo(on = true) }
        runCurrent()

        screen.cancel()
        answer.complete(SwitchReport(on, changed = true))
        runCurrent()

        assertEquals(on, store.read().measurements)
        assertEquals(confirmed, store.read().lastSwitch)
    }
}
