package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.Measurements
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.StepDataReport
import emirkuljanin.one.ring.core.ble.ConnectedRing
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingLinkGate
import emirkuljanin.one.ring.core.settings.MeasurementSwitch
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.PairedRingStore
import emirkuljanin.one.ring.core.testing.FakeConnectedRing
import emirkuljanin.one.ring.core.testing.FakeKeyVault
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.core.testing.FakeRingTransport
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** What it doesn't share with the measurements. [MeasurementSwitcherTest] covers the rest of [RingSwitch]. */
@OptIn(ExperimentalTime::class)
class StepDataSwitcherTest {
    private val now = Instant.parse("2026-12-25T12:00:00Z")
    private val core = FakeRingCore()
    private val ring = FakeConnectedRing()
    private val transport = FakeRingTransport(ring)
    private val store = FakePairedRingStore(
        PairedRing(core.serial, ring.peripheralId, Instant.parse("2026-12-22T12:00:00Z")),
    )
    private val vault = FakeKeyVault(mapOf(core.serial to FakeRingCore.SYNTHETIC_KEY))
    private val attempt = MeasurementSwitch(on = true, at = now)

    private fun TestScope.switcher(pairedRingStore: PairedRingStore = store, demo: Boolean = false) =
        DefaultStepDataSwitcher(
            realCore = core,
            ringSwitch = RingSwitch(
                connector = RingConnector(transport, RingLinkGate()),
                keyVault = vault,
                pairedRingStore = pairedRingStore,
                isDemo = { demo },
                clock = object : Clock {
                    override fun now(): Instant = now
                },
                scope = backgroundScope,
            ),
        )

    @Test
    fun switchesOnlyTheStepDataAndRecordsWhen() = runTest {
        val measurements = Measurements(heartRateOn = true, spo2On = true)
        store.saveMeasurements(core.serial, measurements)

        for (on in listOf(true, false)) {
            assertEquals(SwitchResult.Done(on), switcher().switchTo(on))
            assertEquals(on, store.read().stepDataOn)
            assertEquals(attempt.copy(on = on, confirmed = true), store.read().lastStepDataSwitch)
        }

        assertEquals(listOf<Pair<ConnectedRing, Boolean>>(ring to true, ring to false), core.stepDataCalls)
        assertEquals(true, core.lastStepDataHadKey)
        assertTrue(core.switchCalls.isEmpty())
        assertEquals(measurements, store.read().measurements)
        assertNull(store.read().lastSwitch)
    }

    @Test
    fun aRefusalIsStoredAndStaysAnAttempt() = runTest {
        core.onStepData = { StepDataReport(on = false, changed = false) }

        assertEquals(SwitchResult.Done(false), switcher().switchTo(on = true))
        assertEquals(false, store.read().stepDataOn)
        assertEquals(attempt, store.read().lastStepDataSwitch)
    }

    /** The command may have reached the ring, so the attempt is on record before it's sent. */
    @Test
    fun aDroppedLinkLeavesTheAttemptOnRecord() = runTest {
        core.onStepData = {
            assertEquals(attempt, store.read().lastStepDataSwitch)
            throw RingError.Interrupted("link dropped")
        }

        assertIs<RingError.Interrupted>(assertIs<SwitchResult.Failed>(switcher().switchTo(on = true)).error)
        assertEquals(attempt, store.read().lastStepDataSwitch)
        assertNull(store.read().stepDataOn)
    }

    @Test
    fun withoutARecordOrWithDemoDataNothingIsSent() = runTest {
        val full = object : PairedRingStore by store {
            override suspend fun saveStepDataAttempt(serial: String, on: Boolean, at: Instant): Boolean =
                throw RingError.Internal("disk full")
        }

        assertIs<SwitchResult.Failed>(switcher(pairedRingStore = full).switchTo(on = true))
        assertEquals(SwitchResult.NotAvailable, switcher(demo = true).switchTo(on = true))
        assertTrue(core.stepDataCalls.isEmpty())
    }
}
