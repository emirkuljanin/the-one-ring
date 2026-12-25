package emirkuljanin.one.ring.ui.measurements

import emirkuljanin.one.ring.core.Measurements
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.SwitchResult
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.testing.FakeBlePermissions
import emirkuljanin.one.ring.core.testing.FakeMeasurementSwitcher
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.ui.bluetooth.KEY_REJECTED
import emirkuljanin.one.ring.ui.measurements.MeasurementsUiState.Hidden
import emirkuljanin.one.ring.ui.measurements.MeasurementsUiState.Shown
import emirkuljanin.one.ring.ui.measurements.MeasurementsUiState.Status
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.english
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class MeasurementsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val serial = "FAKE00001234"
    private val switchedAt = Instant.parse("2026-12-22T23:30:00Z")
    private val ring = PairedRing(serial, "00:11:22:33:44:55", switchedAt)
    private val store = FakePairedRingStore(ring)
    private val permissions = FakeBlePermissions()
    private val switcher = FakeMeasurementSwitcher()
    private val demoMode = MutableStateFlow<Boolean?>(false)
    private val off = Measurements(heartRateOn = false, spo2On = false)
    private val on = Measurements(heartRateOn = true, spo2On = true)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.observed() =
        MeasurementsViewModel(switcher, permissions, demoMode, store.settings, TimeZone.of("Europe/Sarajevo")).also {
            backgroundScope.launch { it.state.collect {} }
            advanceUntilIdle()
        }

    private fun TestScope.problemAfter(result: SwitchResult<Measurements>, on: Boolean = true): UiText? {
        switcher.onSwitch = { result }
        val vm = observed()
        vm.switchMeasurements(on)
        advanceUntilIdle()
        return (vm.state.value as Shown).problem
    }

    @Test
    fun hiddenWithDemoDataAndWithoutARing() = runTest(dispatcher) {
        val vm = observed()
        assertEquals(Shown("…1234", Status.NotAsked), vm.state.value)

        for (demo in listOf(true, null)) {
            demoMode.value = demo
            advanceUntilIdle()
            assertEquals(Hidden, vm.state.value)
        }

        demoMode.value = false
        store.settings.value = store.settings.value.copy(ring = null)
        advanceUntilIdle()
        assertEquals(Hidden, vm.state.value)
    }

    @Test
    fun aRingThatDidNotSayIsNotTheSameAsNeverAsked() = runTest(dispatcher) {
        store.saveMeasurements(serial, null)
        assertEquals(Shown("…1234", Status.NoAnswer), observed().state.value)
    }

    @Test
    fun namesWhatIsOnAndOff() = runTest(dispatcher) {
        val vm = observed()
        val expected = mapOf(
            off to Triple(null, "daytime heart rate and blood oxygen", true),
            Measurements(heartRateOn = true, spo2On = false) to Triple("daytime heart rate", "blood oxygen", false),
            Measurements(heartRateOn = false, spo2On = true) to Triple("blood oxygen", "daytime heart rate", false),
            on to Triple("daytime heart rate and blood oxygen", null, false),
        )
        for ((measurements, texts) in expected) {
            store.saveMeasurements(serial, measurements)
            advanceUntilIdle()
            assertEquals(texts, vm.known().run { Triple(on?.english(), off?.english(), showsResetHint) })
        }
    }

    @Test
    fun aCutOffLiveMeasurementShowsAndCanBePutBack() = runTest(dispatcher) {
        store.saveMeasurements(serial, Measurements(heartRateOn = false, spo2On = true, heartRateLeftLive = true))
        val status = observed().known()
        assertTrue(status.showsLeftLive)
        assertEquals("daytime heart rate", status.off?.english(), "so Enable is offered")
    }

    /** With nothing else on, it still isn't "off": the ring sends every heartbeat. */
    @Test
    fun aRingLeftLiveIsNeverOff() = runTest(dispatcher) {
        val leftLive = Measurements(heartRateOn = false, spo2On = false, heartRateLeftLive = true)
        store.saveMeasurements(serial, leftLive)
        assertFalse(observed().known().showsResetHint)
        assertEquals(
            "The ring didn't stop measuring daytime heart rate: put it on its charger and try again",
            problemAfter(SwitchResult.Done(leftLive), on = false)?.english(),
        )
    }

    @Test
    fun aSwitchRunsOnceAndShowsTheLocalDate() = runTest(dispatcher) {
        store.saveMeasurements(serial, off)
        val answer = CompletableDeferred<Unit>()
        switcher.onSwitch = {
            answer.await()
            store.saveSwitchAttempt(serial, on = true, switchedAt)
            store.saveMeasurements(serial, on, confirmsSwitch = true)
            SwitchResult.Done(on)
        }
        val vm = observed()
        assertTrue(switcher.runs.isEmpty(), "never by itself")

        vm.switchMeasurements(on = true)
        vm.switchMeasurements(on = true) // a double tap
        advanceUntilIdle()
        assertEquals(true, (vm.state.value as Shown).isSwitching)

        answer.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(true), switcher.runs)
        assertEquals("Last enabled from this phone on Wed 23 Dec.", vm.lastSwitch())
    }

    @Test
    fun turningOffIsItsOwnCommand() = runTest(dispatcher) {
        store.saveMeasurements(serial, on)
        val vm = observed()

        vm.switchMeasurements(on = false)
        advanceUntilIdle()

        assertEquals(listOf(false), switcher.runs)
    }

    /** The link dropped before the ring confirmed: the next sync tells the result, and only the attempt is known. */
    @Test
    fun anUnconfirmedRunIsShownAsTried() = runTest(dispatcher) {
        store.saveSwitchAttempt(serial, on = true, switchedAt)
        store.saveMeasurements(serial, on)
        val vm = observed()
        assertEquals("Last tried to enable them from this phone on Wed 23 Dec.", vm.lastSwitch())

        store.saveSwitchAttempt(serial, on = false, switchedAt)
        advanceUntilIdle()
        assertEquals("Last tried to turn them off from this phone on Wed 23 Dec.", vm.lastSwitch())

        store.saveMeasurements(serial, off, confirmsSwitch = true)
        advanceUntilIdle()
        assertEquals("Last turned off from this phone on Wed 23 Dec.", vm.lastSwitch())
    }

    /** The record of the last switch survives a new pairing, but it no longer explains why both are off. */
    @Test
    fun theResetHintComesBackWhenTheRingIsPairedAgain() = runTest(dispatcher) {
        store.saveSwitchAttempt(serial, on = true, switchedAt)
        store.saveMeasurements(serial, off)
        val vm = observed()
        assertFalse(vm.known().showsResetHint, "switched since the pairing")

        store.save(ring.copy(pairedAt = switchedAt + 1.days), keyNeedsBackup = true)
        store.saveMeasurements(serial, off)
        advanceUntilIdle()
        assertTrue(vm.known().showsResetHint)
        assertEquals("Last tried to enable them from this phone on Wed 23 Dec.", vm.lastSwitch())

        store.saveMeasurements(serial, Measurements(heartRateOn = true, spo2On = false))
        advanceUntilIdle()
        assertFalse(vm.known().showsResetHint, "one is on")
    }

    private fun MeasurementsViewModel.known() = (state.value as Shown).status as Status.Known

    private fun MeasurementsViewModel.lastSwitch(): String? = known().lastSwitch?.english()

    @Test
    fun aDeniedPermissionNeverTouchesTheRing() = runTest(dispatcher) {
        store.saveMeasurements(serial, off)
        permissions.result = PermissionResult.BluetoothOff
        val vm = observed()

        vm.switchMeasurements(on = true)
        advanceUntilIdle()

        assertEquals("Turn on Bluetooth", (vm.state.value as Shown).problem?.english())
        assertFalse((vm.state.value as Shown).isSwitching)
        assertTrue(switcher.runs.isEmpty())
    }

    @Test
    fun everyProblemSaysWhatToDo() = runTest(dispatcher) {
        store.saveMeasurements(serial, Measurements(heartRateOn = true, spo2On = false))
        val bond = RingError.Transport(RingError.Transport.Kind.BondRequired, "bond")
        val refused = Measurements(heartRateOn = true, spo2On = false)

        assertEquals(
            "The ring didn't start measuring blood oxygen: put it on its charger and try again",
            problemAfter(SwitchResult.Done(refused))?.english(),
        )
        assertEquals(
            "The ring didn't stop measuring daytime heart rate: put it on its charger and try again",
            problemAfter(SwitchResult.Done(refused), on = false)?.english(),
        )
        assertEquals(KEY_REJECTED, problemAfter(SwitchResult.Failed(RingError.KeyRejected)))
        assertEquals(
            "The link dropped: put the ring on its charger and try again",
            problemAfter(SwitchResult.Failed(RingError.Interrupted("x")))?.english(),
        )
        assertEquals(
            "The ring didn't recognise this phone. Put the ring on its charger and try again. " +
                "Don't remove it in the phone's Bluetooth settings: the ring may not let this phone back in.",
            problemAfter(SwitchResult.Failed(bond))?.english(),
        )
        assertEquals(
            "Couldn't read the ring: put it on its charger and try again",
            problemAfter(SwitchResult.Failed(RingError.Failed("auth failed for $serial")))?.english(),
        )
        assertEquals(
            "No key for this ring: import it if you saved it, or open Pair ring",
            problemAfter(SwitchResult.NoKey)?.english(),
        )
        assertEquals(
            "The ring is busy with another task: try again in a moment",
            problemAfter(SwitchResult.Busy)?.english(),
        )
    }

    @Test
    fun aProblemEndsOnceItIsDone() = runTest(dispatcher) {
        store.saveMeasurements(serial, off)
        switcher.onSwitch = { SwitchResult.Failed(RingError.Interrupted("x")) }
        val vm = observed()
        vm.switchMeasurements(on = true)
        advanceUntilIdle()

        store.saveMeasurements(serial, on) // the next sync found that it had worked
        advanceUntilIdle()

        assertNull((vm.state.value as Shown).problem)

        vm.switchMeasurements(on = false)
        advanceUntilIdle()
        assertNotNull((vm.state.value as Shown).problem, "still on")

        store.saveMeasurements(serial, off)
        advanceUntilIdle()
        assertNull((vm.state.value as Shown).problem)
    }
}
