package emirkuljanin.one.ring.ui.key

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.FindRingResult
import emirkuljanin.one.ring.core.data.ImportKeyResult
import emirkuljanin.one.ring.core.data.KeyBackupResult
import emirkuljanin.one.ring.core.data.StoredKey
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.core.security.KeyBackupTicket
import emirkuljanin.one.ring.core.testing.FakeBlePermissions
import emirkuljanin.one.ring.core.testing.FakePairingRepository
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.ui.text.english
import kotlinx.coroutines.CompletableDeferred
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
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Key backup and key import. The key passes through; it never ends up in a UiState. */
@OptIn(ExperimentalCoroutinesApi::class)
class KeyViewModelsTest {
    private val dispatcher = StandardTestDispatcher()
    private val key = FakeRingCore.SYNTHETIC_KEY
    private val repository = FakePairingRepository()
    private val permissions = FakeBlePermissions()
    private val ticket = KeyBackupTicket()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun theKeyIsShownOnlyAfterAConfirmAndHiddenWhenSaved() = runTest(dispatcher) {
        val vm = KeyBackupViewModel(repository, ticket)
        assertEquals(KeyBackupUiState.Ask(), vm.state.value)

        vm.show()
        advanceUntilIdle()
        assertEquals(KeyBackupUiState.Showing, vm.state.value)

        repository.backupDue = true
        vm.saved()
        advanceUntilIdle()
        assertFalse(repository.backupDue)
        assertEquals(KeyBackupUiState.Saved, vm.state.value)
    }

    @Test
    fun leavingHidesTheKeyAlsoWhileItLoads() = runTest(dispatcher) {
        repository.backup = KeyBackupResult.Ready(ticket.offer(key))
        val vm = KeyBackupViewModel(repository, ticket)
        vm.show()
        advanceUntilIdle()
        vm.hide()
        assertNull(ticket.peek())
        assertEquals(KeyBackupUiState.Ask(), vm.state.value)

        repository.backupGate = CompletableDeferred()
        vm.show()
        advanceUntilIdle()
        vm.hide()
        repository.backupGate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(KeyBackupUiState.Ask(), vm.state.value, "coming back asks first")
    }

    @Test
    fun aMissingOrUnreadableKeySaysSo() = runTest(dispatcher) {
        val vm = KeyBackupViewModel(repository, ticket)

        repository.backup = KeyBackupResult.NoKey
        vm.show()
        advanceUntilIdle()
        assertEquals(
            "This phone has no ring key yet",
            assertIs<KeyBackupUiState.Ask>(vm.state.value).problem?.english(),
        )

        repository.backup = KeyBackupResult.Failed(RingError.Failed("tampered"))
        vm.show()
        advanceUntilIdle()
        assertTrue(
            "import it if you saved it" in assertIs<KeyBackupUiState.Ask>(vm.state.value).problem?.english().orEmpty(),
        )
    }

    @Test
    fun importOnALinkedPhoneNeedsNoBluetooth() = runTest(dispatcher) {
        repository.linked = FakePairingRepository.RING
        val vm = KeyImportViewModel(repository, permissions)

        vm.import(key)
        advanceUntilIdle()

        assertEquals(KeyImportUiState.Done("…1234"), vm.state.value)
        assertEquals(0, permissions.requests + repository.findCalls)
    }

    @Test
    fun importOnANewPhoneFindsTheRingFirstAndAsksBeforeReplacing() = runTest(dispatcher) {
        repository.imported = ImportKeyResult.NeedsReplace
        val vm = KeyImportViewModel(repository, permissions)

        vm.import(key)
        advanceUntilIdle()
        assertTrue(assertIs<KeyImportUiState.Form>(vm.state.value).askReplace)

        vm.import(key, replace = true)
        advanceUntilIdle()
        assertIs<KeyImportUiState.Done>(vm.state.value)
        assertEquals(1, repository.findCalls, "the second yes doesn't connect again")
        assertEquals(listOf(false, true), repository.importCalls.map { it.second })
    }

    @Test
    fun aTypoIsCaughtBeforeAnythingConnects() = runTest(dispatcher) {
        repository.validKey = false
        val vm = KeyImportViewModel(repository, permissions)

        vm.import("oops")
        advanceUntilIdle()

        assertTrue("32 characters" in assertIs<KeyImportUiState.Form>(vm.state.value).problem?.english().orEmpty())
        assertEquals(0, permissions.requests + repository.findCalls)
    }

    /** The ring already has the key being imported: a reset would throw that away. */
    @Test
    fun aFailedImportNeverHintsAtAReset() = runTest(dispatcher) {
        val vm = KeyImportViewModel(repository, permissions)
        for (error in listOf(
            RingError.Interrupted("link dropped"),
            RingError.Transport(RingError.Transport.Kind.BondRequired, "bond"),
            RingError.Internal("keystore"),
            RingError.Failed("no answer"),
        )) {
            repository.found = FindRingResult.Failed(error)
            vm.import(key)
            advanceUntilIdle()
            val problem = assertIs<KeyImportUiState.Form>(vm.state.value).problem?.english().orEmpty()
            assertTrue(problem.isNotEmpty())
            assertFalse("reset" in problem, problem)
        }
    }

    @Test
    fun importProblemsReturnToTheForm() = runTest(dispatcher) {
        val vm = KeyImportViewModel(repository, permissions)
        suspend fun problem(): String? {
            vm.import(key)
            advanceUntilIdle()
            return assertIs<KeyImportUiState.Form>(vm.state.value).problem?.english()
        }

        permissions.result = PermissionResult.BluetoothOff
        assertEquals("Turn on Bluetooth", problem())
        permissions.result = PermissionResult.Granted
        repository.found = FindRingResult.Demo
        assertEquals("Turn off demo data first", problem())
        repository.found = FindRingResult.Found(FakePairingRepository.RING, StoredKey.None)
        repository.imported = ImportKeyResult.Failed(RingError.Failed("keystore"))
        assertEquals("Couldn't save the key on this phone: try again", problem())
        repository.validKey = null
        assertEquals("Something went wrong on this phone: try again", problem(), "not \"that isn't a ring key\"")
        repository.validKey = true
        repository.imported = ImportKeyResult.Busy
        assertTrue("busy" in problem().orEmpty())
    }
}
