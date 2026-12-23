package emirkuljanin.one.ring.ui.pairing

import androidx.lifecycle.ViewModelStore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.FindRingResult
import emirkuljanin.one.ring.core.data.InstallKeyResult
import emirkuljanin.one.ring.core.data.Installation
import emirkuljanin.one.ring.core.data.KeyBackupResult
import emirkuljanin.one.ring.core.data.StoredKey
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.core.security.KeyBackupTicket
import emirkuljanin.one.ring.core.settings.PairedRingStore
import emirkuljanin.one.ring.core.settings.SyncTrigger
import emirkuljanin.one.ring.core.testing.FakeBlePermissions
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.core.testing.FakePairingRepository
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.core.testing.FakeSyncCoordinator
import emirkuljanin.one.ring.ui.text.english
import kotlinx.coroutines.CompletableDeferred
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
    private val demoMode = MutableStateFlow<Boolean?>(false)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    /** Past the first moment, in which the settings are read. */
    private fun TestScope.viewModel() =
        PairingViewModel(repository, permissions, sync, store, ticket, demoMode).also { advanceUntilIdle() }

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

        assertEquals(PairingUiState.Confirm("…1234", StoredKey.None), vm.state.value)
        assertTrue(repository.installCalls.isEmpty())

        repository.backupDue = true // stored by the install
        vm.installKey()
        vm.installKey() // a double tap
        advanceUntilIdle()

        assertEquals(listOf(FakePairingRepository.RING to false), repository.installCalls)
        assertEquals(PairingUiState.BackUpKey, vm.state.value)
    }

    @Test
    fun savingTheKeyHidesItAndOffersASync() = runTest(dispatcher) {
        val vm = atConfirm()
        vm.installKey()
        advanceUntilIdle()
        repository.backupDue = true

        vm.keySaved()
        advanceUntilIdle()
        assertFalse(repository.backupDue)
        assertEquals(PairingUiState.Done, vm.state.value)

        vm.syncNow()
        advanceUntilIdle()
        assertEquals(listOf(SyncTrigger.Manual), sync.triggers)
    }

    /** After a failed pairing or a restart: the reminder is stored, so the screen starts there. */
    @Test
    fun aKeyThatStillNeedsItsBackupComesFirst() = runTest(dispatcher) {
        repository.backupDue = true
        assertEquals(PairingUiState.BackUpKey, viewModel().state.value)

        val ready = repository.backup
        repository.backup = KeyBackupResult.Failed(RingError.Internal("keystore"))
        val vm = viewModel()
        assertTrue("try again" in assertIs<PairingUiState.KeyNotShown>(vm.state.value).problem.english())

        repository.backup = ready
        vm.retry()
        advanceUntilIdle()
        assertEquals(PairingUiState.BackUpKey, vm.state.value, "reads the key again, never a ticked checklist")
    }

    @Test
    fun readingTheKeyAgainShowsProgressAndRunsOnce() = runTest(dispatcher) {
        repository.backupDue = true
        repository.backup = KeyBackupResult.Failed(RingError.Internal("keystore"))
        val vm = viewModel()
        repository.backupGate = CompletableDeferred()

        vm.retry()
        assertIs<PairingUiState.Working>(vm.state.value)
        vm.retry() // a double tap
        assertIs<PairingUiState.Working>(vm.state.value)

        repository.backupGate?.complete(Unit)
        advanceUntilIdle()
        assertIs<PairingUiState.KeyNotShown>(vm.state.value)
    }

    /** Never "backed up", never "your backup", and a way on: import it, or pair a ring. */
    @Test
    fun aLostKeySaysSoAndDoesNotBlockPairing() = runTest(dispatcher) {
        repository.backupDue = true
        for (lost in listOf(KeyBackupResult.NoKey, KeyBackupResult.Failed(RingError.Failed("unreadable")))) {
            repository.backup = lost
            repository.installation.value = Installation.Ended(InstallKeyResult.Paired)
            val vm = viewModel()
            val state = assertIs<PairingUiState.KeyNotShown>(vm.state.value)
            assertFalse(state.canRetry)
            assertTrue("never backed up" in state.problem.english())
            if (lost is KeyBackupResult.Failed) assertTrue("official app can't reset" in state.problem.english())

            vm.retry()
            assertEquals(PairingUiState.Checklist(), vm.state.value, "nothing is ticked for the user")
        }
    }

    @Test
    fun afterAnEarlierInstallFailedTheChecklistStartsUnticked() = runTest(dispatcher) {
        val failure = InstallKeyResult.Failed(RingError.Interrupted("link dropped"), ringMayHaveKey = true)
        repository.installation.value = Installation.Ended(failure)
        val vm = viewModel()

        vm.retry()

        assertFalse(assertIs<PairingUiState.Checklist>(vm.state.value).canContinue)
    }

    @Test
    fun aSettingThatCannotBeSavedIsSaid() = runTest(dispatcher) {
        demoMode.value = true
        val full = object : PairedRingStore by store {
            override suspend fun setDemoOverride(on: Boolean?) = throw RingError.Internal("disk full")
        }
        val vm = PairingViewModel(repository, permissions, sync, full, ticket, demoMode)
        advanceUntilIdle()

        vm.turnOffDemo()
        advanceUntilIdle()

        assertTrue("try again" in assertIs<PairingUiState.DemoData>(vm.state.value).problem?.english().orEmpty())
    }

    /** Installed, left, and backed up on the Device tab: the key isn't shown again without asking. */
    @Test
    fun aKeyThatWasBackedUpMeanwhileIsNotShownAgain() = runTest(dispatcher) {
        repository.installation.value = Installation.Ended(InstallKeyResult.Paired)

        assertEquals(PairingUiState.Done, viewModel().state.value)
    }

    @Test
    fun twoOpenPairingScreensBothLeaveTheSpinner() = runTest(dispatcher) {
        repository.installation.value = Installation.Running
        val screens = listOf(viewModel(), viewModel())

        val failure = InstallKeyResult.Failed(RingError.Interrupted("link dropped"), ringMayHaveKey = false)
        repository.installation.value = Installation.Ended(failure)
        advanceUntilIdle()

        assertTrue(screens.none { it.state.value is PairingUiState.Working })
    }

    @Test
    fun closingTheScreenTakesTheKeyOutOfMemory() = runTest(dispatcher) {
        repository.backupDue = true
        repository.backup = KeyBackupResult.Ready(ticket.offer(FakeRingCore.SYNTHETIC_KEY))
        val viewModels = ViewModelStore().apply { put("pairing", viewModel()) }
        assertEquals(FakeRingCore.SYNTHETIC_KEY, ticket.peek())

        viewModels.clear()

        assertNull(ticket.peek())
    }

    @Test
    fun anInstallThatOutlivedItsScreenShowsItsEnd() = runTest(dispatcher) {
        repository.installation.value = Installation.Running
        val vm = viewModel()
        assertIs<PairingUiState.Working>(vm.state.value)

        val failure = InstallKeyResult.Failed(RingError.Interrupted("link dropped"), ringMayHaveKey = true)
        repository.installation.value = Installation.Ended(failure)
        advanceUntilIdle()

        assertTrue(assertIs<PairingUiState.Failed>(vm.state.value).canTrySync)
        assertNull(repository.installation.value, "shown once")
    }

    @Test
    fun everyOtherInstallResultSaysNothingWasSent() = runTest(dispatcher) {
        suspend fun after(result: InstallKeyResult): PairingUiState {
            repository.installed = result
            val vm = atConfirm()
            vm.installKey()
            advanceUntilIdle()
            return vm.state.value
        }

        val different = assertIs<PairingUiState.Failed>(after(InstallKeyResult.DifferentRing)).message.english()
        assertTrue("different ring" in different, different)
        val unreadable = assertIs<PairingUiState.Failed>(after(InstallKeyResult.KeyUnreadable)).message.english()
        assertTrue("Nothing was sent" in unreadable && "import or replace" in unreadable, unreadable)
        assertTrue("busy" in assertIs<PairingUiState.Failed>(after(InstallKeyResult.Busy)).message.english())
        assertEquals(PairingUiState.DemoData(), after(InstallKeyResult.Demo))
    }

    @Test
    fun nothingShowsUntilTheSettingsAreRead() = runTest(dispatcher) {
        demoMode.value = null
        val vm = viewModel()
        assertEquals(PairingUiState.Starting, vm.state.value)

        demoMode.value = false
        advanceUntilIdle()
        assertIs<PairingUiState.Checklist>(vm.state.value)
    }

    @Test
    fun aStoredKeyIsOfferedAgain() = runTest(dispatcher) {
        repository.found = FindRingResult.Found(FakePairingRepository.RING, StoredKey.Present)
        assertEquals(PairingUiState.Confirm("…1234", StoredKey.Present), atConfirm().state.value)
    }

    @Test
    fun replacingAnUnreadableKeyTakesTwoYeses() = runTest(dispatcher) {
        repository.found = FindRingResult.Found(FakePairingRepository.RING, StoredKey.Unreadable)
        val vm = viewModel()
        vm.replaceKey()
        assertIs<PairingUiState.Checklist>(vm.state.value, "only from its own step")
        vm.tickAll()
        vm.findRing()
        advanceUntilIdle()
        assertEquals(PairingUiState.KeyUnreadable("…1234"), vm.state.value)

        vm.installKey()
        assertEquals(PairingUiState.KeyUnreadable("…1234"), vm.state.value, "not without the warning")
        vm.replaceKey()
        vm.replaceKey() // a double tap
        advanceUntilIdle()
        assertEquals(PairingUiState.Confirm("…1234", StoredKey.Unreadable), vm.state.value)
        assertTrue(repository.installCalls.isEmpty())

        vm.installKey()
        advanceUntilIdle()
        assertEquals(listOf(FakePairingRepository.RING to true), repository.installCalls)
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
            return checklist.problem?.english()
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
        repository.installed = InstallKeyResult.Failed(raw, ringMayHaveKey = true)
        val vm = atConfirm()

        vm.installKey()
        advanceUntilIdle()

        val failed = assertIs<PairingUiState.Failed>(vm.state.value)
        assertFalse("FAKE00001234" in failed.message.english())
        assertTrue("trying again is safe" in failed.message.english())
        assertTrue(failed.canTrySync)

        vm.retry()
        assertTrue(assertIs<PairingUiState.Checklist>(vm.state.value).canContinue)
        vm.installKey()
        advanceUntilIdle()
        assertEquals(1, repository.installCalls.size, "a retry asks for confirmation again")
    }

    @Test
    fun beforeTheKeyIsSavedAFailureSaysNothingWasSent() = runTest(dispatcher) {
        repository.installed = InstallKeyResult.Failed(RingError.Failed("keystore"), ringMayHaveKey = false)
        val vm = atConfirm()

        vm.installKey()
        advanceUntilIdle()

        val failed = assertIs<PairingUiState.Failed>(vm.state.value)
        assertTrue("Nothing was sent to the ring" in failed.message.english())
        assertFalse(failed.canTrySync)
    }

    @Test
    fun demoDataHasToBeTurnedOffFirst() = runTest(dispatcher) {
        demoMode.value = true
        val vm = viewModel()
        assertEquals(PairingUiState.DemoData(), vm.state.value)

        vm.turnOffDemo()
        advanceUntilIdle()
        assertEquals(false, store.read().demoOverride)
        demoMode.value = false // AppContainer derives it from the store
        advanceUntilIdle()

        assertIs<PairingUiState.Checklist>(vm.state.value)
    }
}
