package emirkuljanin.one.ring.ui.reminders

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.testing.FakePhoneNotifications
import emirkuljanin.one.ring.core.testing.FakeReminderStore
import emirkuljanin.one.ring.ui.text.english
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class RemindersViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = FakeReminderStore()
    private val notifications = FakePhoneNotifications(allowed = false)
    private val blocked =
        "The phone doesn't allow notifications from The One Ring. Allow them in the phone's settings."

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.observed(expiresAt: Instant? = null) =
        RemindersViewModel(store, notifications, expiresAt, TimeZone.UTC, today = {
            LocalDate(2026, 12, 17)
        }).also { vm ->
            backgroundScope.launch { vm.state.collect {} }
            vm.checkAllowed()
            advanceUntilIdle()
        }

    private fun TestScope.switch(vm: RemindersViewModel, on: Boolean) {
        vm.setOn(on)
        advanceUntilIdle()
    }

    private val RemindersViewModel.problem get() = state.value.problem?.english()

    @Test
    fun switchingOnAsksThePhoneOnce() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        notifications.gate = gate
        val vm = observed()
        assertEquals(RemindersUiState(isEnabled = true), vm.state.value, "off is no reason to complain")

        switch(vm, on = true)
        switch(vm, on = true) // a double tap
        assertEquals(RemindersUiState(isEnabled = false), vm.state.value)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(RemindersUiState(isOn = true, isEnabled = true), vm.state.value)
        assertEquals(1, notifications.asked)

        switch(vm, on = false)
        assertFalse(store.isOn.value)
        assertEquals(1, notifications.asked, "switching off asks nothing")
    }

    @Test
    fun aNoKeepsTheSwitchOffAndSaysWhy() = runTest(dispatcher) {
        notifications.answer = false
        val vm = observed()

        switch(vm, on = true)
        assertFalse(store.isOn.value)
        assertEquals(blocked, vm.problem)

        // Back from the phone's settings.
        notifications.allowed = true
        vm.checkAllowed()
        advanceUntilIdle()
        assertEquals(RemindersUiState(isEnabled = true), vm.state.value)
    }

    @Test
    fun aPermissionTakenAwayLaterIsPointedOut() = runTest(dispatcher) {
        store.isOn.value = true
        val vm = observed()
        assertTrue(vm.state.value.isOn)
        assertEquals(blocked, vm.problem)

        switch(vm, on = false)
        assertEquals(RemindersUiState(isEnabled = true), vm.state.value)
    }

    @Test
    fun aSettingThatCannotBeSavedSaysSo() = runTest(dispatcher) {
        store.problem = RingError.Internal("synthetic")
        val vm = observed()
        switch(vm, on = true)
        assertFalse(vm.state.value.isOn)
        assertEquals("Couldn't save the reminders setting: try again", vm.problem)

        store.problem = null
        switch(vm, on = true)
        assertEquals(RemindersUiState(isOn = true, isEnabled = true), vm.state.value)
    }

    @Test
    fun saysHowLongThisInstallOpens() = runTest(dispatcher) {
        val vm = observed(Instant.parse("2026-12-24T13:05:09Z"))
        assertEquals(
            "The app opens until Thu 24 Dec at 13:05. Before then, install it again over this one.",
            vm.state.value.expiry?.english(),
        )
    }

    /** A paid membership's install opens for a year: without the year, that date looks like today's. */
    @Test
    fun aDateInAnotherYearSaysWhichYear() = runTest(dispatcher) {
        val vm = observed(Instant.parse("2027-12-17T13:05:09Z"))
        assertEquals(
            "The app opens until Fri 17 Dec 2027 at 13:05. Before then, install it again over this one.",
            vm.state.value.expiry?.english(),
        )
    }
}
