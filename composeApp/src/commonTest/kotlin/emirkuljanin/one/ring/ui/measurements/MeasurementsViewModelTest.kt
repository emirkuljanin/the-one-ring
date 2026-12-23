package emirkuljanin.one.ring.ui.measurements

import emirkuljanin.one.ring.core.Measurements
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.EnableResult
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.testing.FakeBlePermissions
import emirkuljanin.one.ring.core.testing.FakeMeasurementEnabler
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.ui.measurements.MeasurementsUiState.Hidden
import emirkuljanin.one.ring.ui.measurements.MeasurementsUiState.Shown
import emirkuljanin.one.ring.ui.measurements.MeasurementsUiState.Status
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
import kotlin.test.assertNull
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class MeasurementsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val serial = "FAKE00001234"
    private val enabledAt = Instant.parse("2026-12-22T23:30:00Z")
    private val store = FakePairedRingStore(PairedRing(serial, "00:11:22:33:44:55", enabledAt))
    private val permissions = FakeBlePermissions()
    private val enabler = FakeMeasurementEnabler()
    private val demoMode = MutableStateFlow<Boolean?>(false)
    private val off = Measurements(heartRateOn = false, spo2On = false)
    private val on = Measurements(heartRateOn = true, spo2On = true)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.observed() =
        MeasurementsViewModel(enabler, permissions, demoMode, store.settings, TimeZone.of("Europe/Sarajevo")).also {
            backgroundScope.launch { it.state.collect {} }
            advanceUntilIdle()
        }

    private fun TestScope.problemAfter(result: EnableResult): String? {
        enabler.onEnable = { result }
        val vm = observed()
        vm.enable()
        advanceUntilIdle()
        return (vm.state.value as Shown).problem
    }

    @Test
    fun hiddenWithDemoDataAndWithoutARing() = runTest(dispatcher) {
        val vm = observed()
        assertEquals(Shown("…1234", Status.Unknown), vm.state.value)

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
    fun namesWhatIsOff() = runTest(dispatcher) {
        val vm = observed()
        val expected = mapOf(
            off to Status.Off("daytime heart rate and SpO2"),
            Measurements(heartRateOn = true, spo2On = false) to Status.Off("SpO2"),
            Measurements(heartRateOn = false, spo2On = true) to Status.Off("daytime heart rate"),
            on to Status.On(enabledOn = null),
        )
        for ((measurements, status) in expected) {
            store.saveMeasurements(serial, measurements)
            advanceUntilIdle()
            assertEquals(Shown("…1234", status), vm.state.value)
        }
    }

    @Test
    fun enablingRunsOnceAndShowsTheLocalDate() = runTest(dispatcher) {
        store.saveMeasurements(serial, off)
        val answer = CompletableDeferred<Unit>()
        enabler.onEnable = {
            answer.await()
            store.saveMeasurements(serial, on, enabledAt)
            EnableResult.Done(on)
        }
        val vm = observed()
        assertEquals(0, enabler.runs, "never by itself")

        vm.enable()
        vm.enable() // a double tap
        advanceUntilIdle()
        assertEquals(true, (vm.state.value as Shown).isEnabling)

        answer.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, enabler.runs)
        assertEquals(Shown("…1234", Status.On(enabledOn = "Wed 23 Dec")), vm.state.value)
    }

    /** The link dropped before the ring confirmed: the next sync finds them on, and only the attempt is known. */
    @Test
    fun anUnconfirmedRunIsShownAsTried() = runTest(dispatcher) {
        store.saveEnableAttempt(serial, enabledAt)
        store.saveMeasurements(serial, on)
        val vm = observed()
        assertEquals(Shown("…1234", Status.On(enabledOn = null, triedOn = "Wed 23 Dec")), vm.state.value)

        store.saveMeasurements(serial, on, enabledAt)
        advanceUntilIdle()
        assertEquals(Shown("…1234", Status.On(enabledOn = "Wed 23 Dec")), vm.state.value)
    }

    @Test
    fun aDeniedPermissionNeverTouchesTheRing() = runTest(dispatcher) {
        store.saveMeasurements(serial, off)
        permissions.result = PermissionResult.BluetoothOff
        val vm = observed()

        vm.enable()
        advanceUntilIdle()

        assertEquals("Turn on Bluetooth", (vm.state.value as Shown).problem)
        assertFalse((vm.state.value as Shown).isEnabling)
        assertEquals(0, enabler.runs)
    }

    @Test
    fun everyProblemSaysWhatToDo() = runTest(dispatcher) {
        store.saveMeasurements(serial, off)
        val bond = RingError.Transport(RingError.Transport.Kind.BondRequired, "bond")
        val refused = Measurements(heartRateOn = true, spo2On = false)

        assertEquals(
            "The ring didn't switch on SpO2: put it on its charger and try again",
            problemAfter(EnableResult.Done(refused)),
        )
        assertEquals(
            "The link dropped: put the ring on its charger and try again",
            problemAfter(EnableResult.Failed(RingError.Interrupted("x"))),
        )
        assertEquals(
            "The phone lost its bond with the ring: pair it again",
            problemAfter(EnableResult.Failed(bond)),
        )
        assertEquals(
            "Couldn't read the ring: put it on its charger and try again",
            problemAfter(EnableResult.Failed(RingError.Failed("auth failed for $serial"))),
        )
        assertEquals(
            "No key for this ring: import it if you saved it, or open Pair ring",
            problemAfter(EnableResult.NoKey),
        )
        assertEquals("The ring is busy with another task: try again in a moment", problemAfter(EnableResult.Busy))
    }

    @Test
    fun aProblemEndsOnceTheyAreOn() = runTest(dispatcher) {
        store.saveMeasurements(serial, off)
        enabler.onEnable = { EnableResult.Failed(RingError.Interrupted("x")) }
        val vm = observed()
        vm.enable()
        advanceUntilIdle()

        store.saveMeasurements(serial, on) // the next sync found that it had worked
        advanceUntilIdle()

        assertNull((vm.state.value as Shown).problem)
    }
}
