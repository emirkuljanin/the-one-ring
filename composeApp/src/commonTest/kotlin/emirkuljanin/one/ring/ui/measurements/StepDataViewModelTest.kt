package emirkuljanin.one.ring.ui.measurements

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.SwitchResult
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.testing.FakeBlePermissions
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.core.testing.FakeStepDataSwitcher
import emirkuljanin.one.ring.ui.measurements.StepDataUiState.Hidden
import emirkuljanin.one.ring.ui.measurements.StepDataUiState.Shown
import emirkuljanin.one.ring.ui.measurements.StepDataUiState.Status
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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class StepDataViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val serial = "FAKE00001234"
    private val switchedAt = Instant.parse("2026-12-24T23:30:00Z")
    private val store = FakePairedRingStore(PairedRing(serial, "00:11:22:33:44:55", switchedAt))
    private val permissions = FakeBlePermissions()
    private val switcher = FakeStepDataSwitcher()
    private val demoMode = MutableStateFlow<Boolean?>(false)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.observed() =
        StepDataViewModel(switcher, permissions, demoMode, store.settings, TimeZone.of("Europe/Sarajevo")).also {
            backgroundScope.launch { it.state.collect {} }
            advanceUntilIdle()
        }

    private fun StepDataViewModel.shown() = state.value as Shown

    private fun TestScope.problemAfter(on: Boolean, result: SwitchResult<Boolean>): String? {
        switcher.onSwitch = { result }
        val vm = observed()
        vm.switchStepData(on)
        advanceUntilIdle()
        return vm.shown().problem?.english()
    }

    @Test
    fun hiddenWithDemoDataAndWithoutARing() = runTest(dispatcher) {
        val vm = observed()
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
    fun saysWhatTheRingLastSaid() = runTest(dispatcher) {
        val vm = observed()
        assertEquals(Shown("…1234", Status.NotAsked), vm.state.value)

        for ((answer, status) in listOf(null to Status.NoAnswer, false to Status.Off, true to Status.On)) {
            store.saveStepData(serial, answer)
            advanceUntilIdle()
            assertEquals(Shown("…1234", status), vm.state.value)
        }
    }

    @Test
    fun aSwitchRunsOnceAndShowsTheLocalDate() = runTest(dispatcher) {
        store.saveStepData(serial, on = false)
        val answer = CompletableDeferred<Unit>()
        switcher.onSwitch = {
            answer.await()
            store.saveStepDataAttempt(serial, on = true, switchedAt)
            store.saveStepData(serial, on = true, confirmsSwitch = true)
            SwitchResult.Done(true)
        }
        val vm = observed()
        assertTrue(switcher.runs.isEmpty(), "never by itself")

        vm.switchStepData(on = true)
        vm.switchStepData(on = true) // a double tap
        advanceUntilIdle()
        assertTrue(vm.shown().isSwitching)

        answer.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(true), switcher.runs)
        assertEquals(Status.On, vm.shown().status)
        assertEquals("Last enabled from this phone on Fri 25 Dec.", vm.shown().lastSwitch?.english())
    }

    @Test
    fun anUnconfirmedRunIsShownAsTried() = runTest(dispatcher) {
        val vm = observed()
        for ((on, text) in listOf(true to "enable it", false to "turn it off")) {
            store.saveStepDataAttempt(serial, on, switchedAt)
            advanceUntilIdle()
            assertEquals("Last tried to $text from this phone on Fri 25 Dec.", vm.shown().lastSwitch?.english())
        }
    }

    @Test
    fun aDeniedPermissionNeverTouchesTheRing() = runTest(dispatcher) {
        permissions.result = PermissionResult.BluetoothOff
        assertEquals("Turn on Bluetooth", problemAfter(on = true, SwitchResult.Done(true)))
        assertTrue(switcher.runs.isEmpty())
    }

    @Test
    fun aRefusalAndAFailureSayWhatToDo() = runTest(dispatcher) {
        val hint = "put it on its charger and try again"
        assertEquals("The ring didn't start recording step data: $hint", problemAfter(true, SwitchResult.Done(false)))
        assertEquals("The ring didn't stop recording step data: $hint", problemAfter(false, SwitchResult.Done(true)))
        assertEquals(
            "The link dropped: put the ring on its charger and try again",
            problemAfter(true, SwitchResult.Failed(RingError.Interrupted("x"))),
        )
        assertEquals(
            "The ring is busy with another task: try again in a moment",
            problemAfter(true, SwitchResult.Busy),
        )
    }

    /** The link dropped after the command arrived: the next sync finds that it had worked. */
    @Test
    fun aProblemEndsOnceItIsDone() = runTest(dispatcher) {
        store.saveStepData(serial, on = false)
        switcher.onSwitch = { SwitchResult.Failed(RingError.Interrupted("x")) }
        val vm = observed()
        vm.switchStepData(on = true)
        advanceUntilIdle()

        store.saveStepData(serial, on = true)
        advanceUntilIdle()

        assertNull(vm.shown().problem)
    }
}
