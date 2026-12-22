package emirkuljanin.one.ring.ui.pairing

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.FindRingResult
import emirkuljanin.one.ring.core.data.InstallKeyResult
import emirkuljanin.one.ring.core.data.StoredKey
import emirkuljanin.one.ring.core.data.SyncTrigger
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.core.security.KeyBackupReason
import emirkuljanin.one.ring.core.security.KeyBackupTicket
import emirkuljanin.one.ring.core.testing.FakeBlePermissions
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.core.testing.FakePairingRepository
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.core.testing.FakeSyncCoordinator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PairingViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakePairingRepository()
    private val permissions = FakeBlePermissions()
    private val sync = FakeSyncCoordinator()
    private val store = FakePairedRingStore()
    private val ticket = KeyBackupTicket()
    private val demoMode = MutableStateFlow(false)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = PairingViewModel(repository, permissions, sync, store, ticket, demoMode)

    private fun PairingViewModel.tickAll() = PairingCheck.entries.forEach { tick(it, on = true) }

    private fun TestScope.atConfirm(): PairingViewModel = viewModel().also {
        it.tickAll()
        it.findRing()
        advanceUntilIdle()
        assertIs<PairingUiState.Confirm>(it.state.value)
    }

    @Test
    fun nothingConnectsUntilEveryBoxIsTicked() = runTest(dispatcher) {
        val vm = viewModel()
        PairingCheck.entries.drop(1).forEach { vm.tick(it, on = true) }

        vm.findRing()
        advanceUntilIdle()

        assertFalse(assertIs<PairingUiState.Checklist>(vm.state.value).canContinue)
        assertEquals(0, permissions.requests + repository.findCalls)
    }

    @Test
    fun theRingIsConfirmedBeforeAnythingIsInstalled() = runTest(dispatcher) {
        val vm = atConfirm()

        assertEquals(PairingUiState.Confirm("…1234", reusesKey = false), vm.state.value)
        assertTrue(repository.installCalls.isEmpty())

        vm.installKey()
        vm.installKey() // a double tap
        advanceUntilIdle()

        assertEquals(listOf(FakePairingRepository.RING), repository.installCalls)
        assertEquals(PairingUiState.BackUpKey, vm.state.value)
    }

    @Test
    fun savingTheKeyHidesItAndOffersASync() = runTest(dispatcher) {
        val vm = atConfirm()
        vm.installKey()
        advanceUntilIdle()
        ticket.offer(FakeRingCore.SYNTHETIC_KEY, KeyBackupReason.JustPaired)

        vm.keySaved()
        assertNull(ticket.peek())
        assertEquals(PairingUiState.Done, vm.state.value)

        vm.syncNow()
        advanceUntilIdle()
        assertEquals(listOf(SyncTrigger.Manual), sync.triggers)
    }

    @Test
    fun aKeyThatStillNeedsItsBackupComesFirst() = runTest(dispatcher) {
        ticket.offer(FakeRingCore.SYNTHETIC_KEY, KeyBackupReason.JustPaired)

        assertEquals(PairingUiState.BackUpKey, viewModel().state.value)
    }

    @Test
    fun anInstallThatFinishesWhileTheUserIsBackAtTheChecklistLeadsToTheBackup() = runTest(dispatcher) {
        val vm = viewModel()
        advanceUntilIdle()

        ticket.offer(FakeRingCore.SYNTHETIC_KEY, KeyBackupReason.JustPaired)
        advanceUntilIdle()

        assertEquals(PairingUiState.BackUpKey, vm.state.value)
    }

    @Test
    fun aStoredKeyIsOfferedAgain() = runTest(dispatcher) {
        repository.found = FindRingResult.Found(FakePairingRepository.RING.copy(storedKey = StoredKey.Present))
        assertTrue(assertIs<PairingUiState.Confirm>(atConfirm().state.value).reusesKey)

        repository.found = FindRingResult.Found(FakePairingRepository.RING.copy(storedKey = StoredKey.Unreadable))
        val vm = viewModel()
        vm.tickAll()
        vm.findRing()
        advanceUntilIdle()
        assertTrue("Import the key" in assertIs<PairingUiState.Failed>(vm.state.value).message)
    }

    @Test
    fun problemsKeepTheChecklistAndSayWhatToDo() = runTest(dispatcher) {
        val vm = viewModel()
        vm.tickAll()
        suspend fun problem(): String? {
            vm.findRing()
            advanceUntilIdle()
            val checklist = assertIs<PairingUiState.Checklist>(vm.state.value)
            assertTrue(checklist.canContinue, "the ticks stay")
            return checklist.problem
        }

        permissions.result = PermissionResult.Denied(permanently = true)
        assertEquals("Bluetooth permission was denied: allow it in the system settings", problem())
        assertEquals(0, repository.findCalls)

        permissions.result = PermissionResult.Granted
        repository.found = FindRingResult.Busy
        assertEquals("The ring is busy with another task: try again in a moment", problem())

        // A refused pairing request can end the link in either way.
        for (error in listOf(
            RingError.Interrupted("link dropped"),
            RingError.Transport(RingError.Transport.Kind.BondRequired, "bond"),
        )) {
            repository.found = FindRingResult.Failed(error)
            assertTrue("Accept the pairing request" in problem().orEmpty())
        }
    }

    @Test
    fun aFailedInstallNeverShowsTheRingsSerialAndCanBeRetried() = runTest(dispatcher) {
        val raw = RingError.Failed("key installed on FAKE00001234 but verification failed")
        repository.installed = InstallKeyResult.Failed(raw, keySaved = true)
        val vm = atConfirm()

        vm.installKey()
        advanceUntilIdle()

        val failed = assertIs<PairingUiState.Failed>(vm.state.value)
        assertFalse("FAKE00001234" in failed.message)
        assertTrue("trying again is safe" in failed.message)
        assertTrue(failed.canTrySync)

        vm.retry()
        assertTrue(assertIs<PairingUiState.Checklist>(vm.state.value).canContinue)
        vm.installKey()
        advanceUntilIdle()
        assertEquals(1, repository.installCalls.size, "a retry asks for confirmation again")
    }

    @Test
    fun beforeTheKeyIsSavedAFailureSaysNothingWasSent() = runTest(dispatcher) {
        repository.installed = InstallKeyResult.Failed(RingError.Failed("keystore"), keySaved = false)
        val vm = atConfirm()

        vm.installKey()
        advanceUntilIdle()

        val failed = assertIs<PairingUiState.Failed>(vm.state.value)
        assertTrue("Nothing was sent to the ring" in failed.message)
        assertFalse(failed.canTrySync)
    }

    @Test
    fun demoDataHasToBeTurnedOffFirst() = runTest(dispatcher) {
        demoMode.value = true
        val vm = viewModel()
        assertEquals(PairingUiState.DemoData, vm.state.value)

        vm.turnOffDemo()
        advanceUntilIdle()
        assertEquals(false, store.demoOverride.first())
        demoMode.value = false // AppContainer derives it from the store
        advanceUntilIdle()

        assertIs<PairingUiState.Checklist>(vm.state.value)
    }
}
