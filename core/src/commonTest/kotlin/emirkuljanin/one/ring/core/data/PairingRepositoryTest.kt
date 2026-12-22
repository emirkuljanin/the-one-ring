package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingLinkGate
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.security.KeyBackupReason
import emirkuljanin.one.ring.core.security.KeyBackupTicket
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.PairedRing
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
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** The store-first rule and everything around it (ring-safety skill → Key lifecycle). */
@OptIn(ExperimentalTime::class)
class PairingRepositoryTest {
    private val key = FakeRingCore.SYNTHETIC_KEY
    private val otherKey = "0".repeat(key.length)
    private val core = FakeRingCore()
    private val serial = core.serial
    private val ring = FakeConnectedRing()
    private val transport = FakeRingTransport(ring)
    private val gate = RingLinkGate()
    private val store = FakePairedRingStore()
    private val ticket = KeyBackupTicket()
    private val now = Instant.parse("2026-12-22T12:00:00Z")
    private val clock = object : Clock {
        override fun now(): Instant = now
    }
    private val confirmed = FoundRing(serial, ring.peripheralId, StoredKey.None)

    private fun TestScope.repository(vault: KeyVault = FakeKeyVault(), demo: Boolean = false) =
        DefaultPairingRepository(
            realCore = core,
            connector = RingConnector(transport, gate),
            keyVault = vault,
            pairedRingStore = store,
            ticket = ticket,
            isDemo = { demo },
            clock = clock,
            scope = backgroundScope,
        )

    @Test
    fun findingARingOnlyReadsItsSerial() = runTest {
        val found = assertIs<FindRingResult.Found>(repository().findRing()).ring

        assertEquals(FoundRing(serial, ring.peripheralId, StoredKey.None), found)
        assertEquals(listOf<RingTarget>(RingTarget.Nearby), transport.connectTargets)
        assertTrue(ring.closed, "the link isn't held while the user decides")
        assertEquals(0, core.pairCalls + core.mintCalls)
        assertNull(store.current())
    }

    @Test
    fun theKeyIsStoredBeforeTheRingHearsOfIt() = runTest {
        val vault = FakeKeyVault()
        var storedByThen: String? = null
        var linkedByThen: PairedRing? = null
        core.onPair = {
            storedByThen = vault.load(serial)
            linkedByThen = store.current()
        }

        val result = repository(vault).installKey(confirmed)

        assertEquals(InstallKeyResult.Paired("…1234"), result)
        assertEquals(key, storedByThen)
        assertEquals(PairedRing(serial, ring.peripheralId, now), linkedByThen)
        assertEquals(listOf<RingTarget>(RingTarget.Remembered(ring.peripheralId)), transport.connectTargets)
        assertTrue(ring.closed)
        assertEquals(KeyBackupReason.JustPaired, ticket.pending.value)
        assertEquals(key, ticket.peek())
    }

    @Test
    fun aKeyThatCannotBeStoredNeverReachesTheRing() = runTest {
        val broken = object : KeyVault by FakeKeyVault() {
            override suspend fun store(serial: String, keyHex: String): Unit = throw RingError.Failed("keystore")
        }

        val failed = assertIs<InstallKeyResult.Failed>(repository(broken).installKey(confirmed))

        assertFalse(failed.keySaved)
        assertEquals(0, core.pairCalls)
        assertNull(store.current())
        assertNull(ticket.peek())
    }

    @Test
    fun aVaultThatSilentlyLosesTheKeyStopsThePairing() = runTest {
        val forgetful = object : KeyVault by FakeKeyVault() {
            override suspend fun store(serial: String, keyHex: String) = Unit
        }

        val failed = assertIs<InstallKeyResult.Failed>(repository(forgetful).installKey(confirmed))

        assertFalse(failed.keySaved)
        assertEquals(0, core.pairCalls)
    }

    @Test
    fun aFailureAfterTheKeyWasSentKeepsTheKeyAndRetriesWithTheSameOne() = runTest {
        val vault = FakeKeyVault()
        core.onPair = { throw RingError.Failed("key installed on $serial but verification failed") }

        val failed = assertIs<InstallKeyResult.Failed>(repository(vault).installKey(confirmed))

        assertTrue(failed.keySaved)
        assertEquals(key, vault.load(serial))
        assertEquals(1, core.mintCalls)

        core.onPair = {}
        assertIs<InstallKeyResult.Paired>(repository(vault).installKey(confirmed))
        assertEquals(1, core.mintCalls, "the stored key is used again, never a new one")
    }

    @Test
    fun anExistingKeyIsNeverReplacedByPairing() = runTest {
        val vault = FakeKeyVault(mapOf(serial to otherKey))

        assertEquals(StoredKey.Present, assertIs<FindRingResult.Found>(repository(vault).findRing()).ring.storedKey)
        repository(vault).installKey(confirmed)

        assertEquals(otherKey, vault.load(serial))
        assertEquals(otherKey, ticket.peek())
        assertEquals(0, core.mintCalls)
    }

    @Test
    fun anUnreadableKeyBlocksPairing() = runTest {
        val unreadable = object : KeyVault by FakeKeyVault() {
            override suspend fun load(serial: String): String? = throw RingError.Failed("tampered")
        }

        val found = assertIs<FindRingResult.Found>(repository(unreadable).findRing()).ring
        assertEquals(StoredKey.Unreadable, found.storedKey)
        assertEquals(InstallKeyResult.KeyUnreadable, repository(unreadable).installKey(found))
        assertEquals(0, core.pairCalls + core.mintCalls)
    }

    @Test
    fun anotherRingThanTheConfirmedOneIsLeftAlone() = runTest {
        val result = repository().installKey(confirmed.copy(serial = "FAKE00009999"))

        assertEquals(InstallKeyResult.DifferentRing, result)
        assertEquals(0, core.pairCalls + core.mintCalls)
    }

    @Test
    fun leavingTheScreenDoesNotStopAnInstall() = runTest {
        val ringAnswers = CompletableDeferred<Unit>()
        core.onPair = { ringAnswers.await() }
        val repository = repository()
        val screen = launch { repository.installKey(confirmed) }
        runCurrent()

        screen.cancel()
        ringAnswers.complete(Unit)
        runCurrent()

        assertEquals(KeyBackupReason.JustPaired, ticket.pending.value)
    }

    @Test
    fun linkErrorsBusyAndDemoAreResults() = runTest {
        assertEquals(FindRingResult.Demo, repository(demo = true).findRing())
        assertEquals(InstallKeyResult.Demo, repository(demo = true).installKey(confirmed))
        assertTrue(transport.connectTargets.isEmpty())

        gate.tryWithLink {
            assertEquals(FindRingResult.Busy, repository().findRing())
            assertEquals(InstallKeyResult.Busy, repository().installKey(confirmed))
        }

        transport.connectError = TransportError.NotFound()
        val error = assertIs<FindRingResult.Failed>(repository().findRing()).error
        assertEquals(RingError.Transport.Kind.NotFound, assertIs<RingError.Transport>(error).kind)
        assertFalse(assertIs<InstallKeyResult.Failed>(repository().installKey(confirmed)).keySaved)
    }

    @Test
    fun anUnexpectedErrorNamesOnlyItsType() = runTest {
        transport.connectError = IllegalStateException("/data/secret/path")

        val error = assertIs<FindRingResult.Failed>(repository().findRing()).error

        assertEquals("unexpected error (IllegalStateException)", error.message)
    }

    @Test
    fun importingAKeyLinksTheRingWithoutTouchingIt() = runTest {
        val vault = FakeKeyVault()

        assertEquals(ImportKeyResult.Imported("…1234"), repository(vault).importKey(confirmed, " $key\n"))

        assertEquals(key, vault.load(serial))
        assertEquals(serial, store.current()?.serial)
        assertTrue(transport.connectTargets.isEmpty())
        assertNull(ticket.pending.value, "an imported key is already backed up")
    }

    @Test
    fun aKeyTypedInGroupsAsTheBackupShowsItIsAccepted() = runTest {
        val vault = FakeKeyVault()
        val typed = key.chunked(4).joinToString(" ")

        assertTrue(repository(vault).isValidKey(typed))
        assertIs<ImportKeyResult.Imported>(repository(vault).importKey(confirmed, typed))

        assertEquals(key, vault.load(serial))
    }

    @Test
    fun importingOverADifferentKeyNeedsASecondYes() = runTest {
        val vault = FakeKeyVault(mapOf(serial to otherKey))
        val repository = repository(vault)

        assertEquals(ImportKeyResult.NeedsReplace, repository.importKey(confirmed, key))
        assertEquals(otherKey, vault.load(serial))

        assertIs<ImportKeyResult.Imported>(repository.importKey(confirmed, key, replace = true))
        assertEquals(key, vault.load(serial))
        assertIs<ImportKeyResult.Imported>(
            repository.importKey(confirmed, key.uppercase()),
            "the same key is no change",
        )
    }

    @Test
    fun aMalformedKeyIsRefused() = runTest {
        val vault = FakeKeyVault()

        assertEquals(ImportKeyResult.InvalidKey, repository(vault).importKey(confirmed, "not a key"))
        assertTrue(vault.serials.isEmpty())
    }

    @Test
    fun theBackupShowsTheLinkedRingsKey() = runTest {
        assertEquals(KeyBackupResult.NoKey, repository().offerBackup())

        store.save(PairedRing(serial, ring.peripheralId, now))
        assertEquals(KeyBackupResult.Ready, repository(FakeKeyVault(mapOf(serial to key))).offerBackup())
        assertEquals(KeyBackupReason.OnRequest, ticket.pending.value)
        assertEquals(key, ticket.peek())
        assertNotNull(repository(FakeKeyVault(mapOf(serial to key))).linkedRing())
    }

    @Test
    fun nothingThatPrintsShowsTheKeyOrTheFullSerial() {
        ticket.offer(key, KeyBackupReason.JustPaired)
        val printed = "$ticket $confirmed ${FindRingResult.Found(confirmed)}"

        assertFalse(key in printed)
        assertFalse(serial in printed)
        assertFalse(ring.peripheralId in printed)
        ticket.clear()
        assertNull(ticket.peek())
        assertNull(ticket.pending.value)
    }
}
