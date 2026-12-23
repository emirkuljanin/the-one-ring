package emirkuljanin.one.ring.ui.status

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.ConnectionTestResult
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.core.platform.UnavailableBlePermissions
import emirkuljanin.one.ring.core.testing.FakeBlePermissions
import emirkuljanin.one.ring.core.testing.FakeConnectionTester
import emirkuljanin.one.ring.ui.text.english
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionTestViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val permissions = FakeBlePermissions()
    private val tester = FakeConnectionTester()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun aGrantedPermissionRunsTheTest() = runTest(dispatcher) {
        val vm = ConnectionTestViewModel(permissions, tester)

        vm.run()
        assertEquals(ConnectionTestUiState.Running, vm.state.value)
        advanceUntilIdle()

        val done = vm.state.value as ConnectionTestUiState.Done
        assertTrue("…1234" in done.message.english())
        assertFalse(done.isError)
        assertEquals(1, tester.runs)
    }

    @Test
    fun aDeniedPermissionNeverTouchesTheRing() = runTest(dispatcher) {
        permissions.result = PermissionResult.Denied(permanently = true)
        val vm = ConnectionTestViewModel(permissions, tester)

        vm.run()
        advanceUntilIdle()

        val done = vm.state.value as ConnectionTestUiState.Done
        assertEquals("Bluetooth permission was denied: allow it in the system settings", done.message.english())
        assertTrue(done.isError)
        assertEquals(0, tester.runs)
    }

    @Test
    fun aRingPairedElsewhereIsAnExpectedAnswerNotAnError() {
        val failed = ConnectionTestResult.Failed(RingError.Transport(RingError.Transport.Kind.BondRequired, "bond"))

        val done = failed.toUiState()

        assertFalse(done.isError)
        assertTrue("this phone isn't paired" in done.message.english())
    }

    @Test
    fun aDroppedLinkIsAnExpectedAnswerToo() {
        val done = ConnectionTestResult.Failed(RingError.Interrupted("link dropped")).toUiState()

        assertFalse(done.isError)
        assertTrue("link dropped" in done.message.english())
    }

    @Test
    fun aMissingRingSaysWhatToDo() {
        val done = ConnectionTestResult.Failed(RingError.Transport(RingError.Transport.Kind.NotFound, "x")).toUiState()

        assertTrue(done.isError)
        assertEquals("No ring found: put it on its charger next to the phone", done.message.english())
    }

    @Test
    fun onOurOwnRingADropOrAMissingBondIsAnError() {
        val drop = ConnectionTestResult.Failed(RingError.Interrupted("link dropped"), toPairedRing = true).toUiState()
        val bond = ConnectionTestResult.Failed(
            RingError.Transport(RingError.Transport.Kind.BondRequired, "bond"),
            toPairedRing = true,
        ).toUiState()

        assertTrue(drop.isError)
        assertFalse("this phone isn't paired" in drop.message.english())
        assertTrue(bond.isError)
        assertEquals(
            "The ring didn't recognise this phone. Put the ring on its charger and try again. " +
                "Don't remove it in the phone's Bluetooth settings: the ring may not let this phone back in.",
            bond.message.english(),
        )
    }

    @Test
    fun theLessCommonAnswersSayWhatToDo() {
        fun transport(kind: RingError.Transport.Kind, message: String = "x") =
            ConnectionTestResult.Failed(RingError.Transport(kind, message)).toUiState()

        assertEquals(
            "Turn on Location: Android 11 and older need it for Bluetooth",
            transport(RingError.Transport.Kind.LocationOff).message.english(),
        )
        assertEquals(
            "Bluetooth error (GATT error 8 during write): try again",
            transport(RingError.Transport.Kind.Gatt, "GATT error 8 during write").message.english(),
        )
        val notReady = "Bluetooth isn't ready: try again in a moment"
        assertEquals(notReady, transport(RingError.Transport.Kind.BluetoothNotReady).message.english())
        assertEquals(notReady, PermissionResult.BluetoothNotReady.toUiState().message.english())
        assertEquals(
            "The ring is busy with another task: try again in a moment",
            ConnectionTestResult.Busy.toUiState().message.english(),
        )
    }

    @Test
    fun withoutAPlatformLinkTheStubsSayItIsComingLater() = runTest(dispatcher) {
        // UnavailableBlePermissions answers "granted"; UnavailableRingTransport then says what's missing.
        val notBuilt = FakeConnectionTester(ConnectionTestResult.Failed(RingError.NotBuiltYet("The Bluetooth link")))
        val vm = ConnectionTestViewModel(UnavailableBlePermissions(), notBuilt)

        vm.run()
        advanceUntilIdle()

        val done = vm.state.value as ConnectionTestUiState.Done
        assertEquals("This part of the app isn't built yet", done.message.english())
    }

    @Test
    fun aSecondTapWhileRunningIsIgnored() = runTest(dispatcher) {
        val vm = ConnectionTestViewModel(permissions, tester)

        vm.run()
        vm.run()
        advanceUntilIdle()

        assertEquals(1, permissions.requests)
    }
}
