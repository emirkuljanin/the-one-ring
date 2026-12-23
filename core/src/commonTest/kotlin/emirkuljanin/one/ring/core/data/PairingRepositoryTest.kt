package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingLinkGate
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.security.KeyBackupTicket
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.PairedRingStore
import emirkuljanin.one.ring.core.settings.RingSettings
import emirkuljanin.one.ring.core.testing.FakeConnectedRing
import emirkuljanin.one.ring.core.testing.FakeKeyVault
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.core.testing.FakeRingTransport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
    private val confirmed = FoundRing(serial, ring.peripheralId)

    private fun TestScope.repository(
        vault: KeyVault = FakeKeyVault(),
        demo: Boolean = false,
        pairedRingStore: PairedRingStore = store,
        scope: CoroutineScope = backgroundScope,
        realCore: RingCore = core,
    ) = DefaultPairingRepository(
        realCore = realCore,
        connector = RingConnector(transport, gate),
        keyVault = vault,
        pairedRingStore = pairedRingStore,
        ticket = ticket,
        isDemo = { demo },
        clock = clock,
        scope = scope,
    )

    @Test
    fun findingARingOnlyReadsItsSerial() = runTest {
        val found = assertIs<FindRingResult.Found>(repository().findRing()).ring

        assertEquals(FoundRing(serial, ring.peripheralId), found)
        assertEquals(listOf<RingTarget>(RingTarget.Nearby), transport.connectTargets)
        assertTrue(ring.closed, "the link isn't held while the user decides")
        assertEquals(0, core.pairCalls + core.mintCalls)
        assertNull(store.read().ring)
    }

    @Test
    fun theKeyIsStoredBeforeTheRingHearsOfIt() = runTest {
        val vault = FakeKeyVault()
        var storedByThen: String? = null
        var linkedByThen: PairedRing? = null
        var reminderByThen = false
        core.onPair = {
            storedByThen = vault.load(serial)
            linkedByThen = store.read().ring
            reminderByThen = store.read().keyNeedsBackup
        }

        val result = repository(vault).installKey(confirmed)

        assertEquals(InstallKeyResult.Paired, result)
        assertEquals(key, storedByThen)
        assertEquals(PairedRing(serial, ring.peripheralId, now), linkedByThen)
        assertEquals(listOf<RingTarget>(RingTarget.Remembered(ring.peripheralId)), transport.connectTargets)
        assertTrue(ring.closed)
        assertTrue(reminderByThen, "a failure or restart from here on must not lose the reminder")
    }

    @Test
    fun aKeyThatCannotBeStoredNeverReachesTheRing() = runTest {
        val broken = object : KeyVault by FakeKeyVault() {
            override suspend fun store(serial: String, keyHex: String): Unit = throw RingError.Failed("keystore")
        }

        val failed = assertIs<InstallKeyResult.Failed>(repository(broken).installKey(confirmed))

        assertFalse(failed.ringMayHaveKey)
        assertEquals(0, core.pairCalls)
        assertNull(store.read().ring)
        assertFalse(store.read().keyNeedsBackup)
    }

    @Test
    fun aVaultThatSilentlyLosesTheKeyStopsThePairing() = runTest {
        val forgetful = object : KeyVault by FakeKeyVault() {
            override suspend fun store(serial: String, keyHex: String) = Unit
        }

        val failed = assertIs<InstallKeyResult.Failed>(repository(forgetful).installKey(confirmed))

        assertFalse(failed.ringMayHaveKey)
        assertEquals(0, core.pairCalls)
    }

    @Test
    fun aFailureAfterTheKeyWasSentKeepsTheKeyAndRetriesWithTheSameOne() = runTest {
        val vault = FakeKeyVault()
        core.onPair = { throw RingError.Failed("key installed on $serial but verification failed") }

        val failed = assertIs<InstallKeyResult.Failed>(repository(vault).installKey(confirmed))

        assertTrue(failed.ringMayHaveKey)
        assertEquals(key, vault.load(serial))
        assertTrue(store.read().keyNeedsBackup, "the ring may hold this key")
        assertEquals(1, core.mintCalls)

        core.onPair = {}
        assertEquals(InstallKeyResult.Paired, repository(vault).installKey(confirmed))
        assertEquals(1, core.mintCalls, "the stored key is used again, never a new one")
    }

    @Test
    fun anExistingKeyIsNeverReplacedByPairing() = runTest {
        val vault = FakeKeyVault(mapOf(serial to otherKey))

        assertEquals(StoredKey.Present, assertIs<FindRingResult.Found>(repository(vault).findRing()).storedKey)
        repository(vault).installKey(confirmed)

        assertEquals(otherKey, vault.load(serial))
        assertEquals(0, core.mintCalls)
    }

    /** An entry that can't be read until something new is stored over it. */
    private class UnreadableVault(private val vault: FakeKeyVault = FakeKeyVault()) : KeyVault by vault {
        val wasReplaced: Boolean get() = vault.serials.isNotEmpty()

        override suspend fun load(serial: String): String? = vault.load(serial) ?: throw RingError.Failed("tampered")
    }

    /** The platform store doesn't answer, so nobody knows what is in it. */
    private fun silent(vault: KeyVault) = object : KeyVault by vault {
        override suspend fun load(serial: String): String? = throw RingError.Interrupted("keystore")
    }

    @Test
    fun anUnreadableKeyIsNotReplacedWithoutAYes() = runTest {
        val vault = UnreadableVault()

        val found = assertIs<FindRingResult.Found>(repository(vault).findRing())
        assertEquals(StoredKey.Unreadable, found.storedKey)
        assertEquals(InstallKeyResult.KeyUnreadable, repository(vault).installKey(found.ring))

        assertEquals(0, core.pairCalls + core.mintCalls)
        assertFalse(vault.wasReplaced)
    }

    @Test
    fun afterAYesTheNewKeyIsStoredBeforeTheRingHearsOfIt() = runTest {
        val vault = UnreadableVault()
        var storedByThen: String? = null
        core.onPair = { storedByThen = vault.load(serial) }

        assertEquals(InstallKeyResult.Paired, repository(vault).installKey(confirmed, replaceUnreadable = true))

        assertEquals(key, storedByThen)
        assertEquals(1, core.mintCalls)
        assertTrue(store.read().keyNeedsBackup, "the new key has no backup yet")
    }

    /** The yes was for a key that can't be read. If it can be read after all, it stays. */
    @Test
    fun aYesNeverReplacesAKeyThatCanBeRead() = runTest {
        val vault = FakeKeyVault(mapOf(serial to otherKey))

        assertEquals(InstallKeyResult.Paired, repository(vault).installKey(confirmed, replaceUnreadable = true))

        assertEquals(otherKey, vault.load(serial))
        assertEquals(0, core.mintCalls)
    }

    @Test
    fun aYesDoesNotReplaceAnythingWhileTheKeyStoreIsSilent() = runTest {
        val vault = FakeKeyVault()

        val result = repository(silent(vault)).installKey(confirmed, replaceUnreadable = true)

        assertFalse(assertIs<InstallKeyResult.Failed>(result).ringMayHaveKey)
        assertTrue(vault.serials.isEmpty(), "the entry may still be fine")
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
        assertEquals(Installation.Running, repository.installation.value)
        assertEquals(InstallKeyResult.Busy, repository.installKey(confirmed), "one install at a time")

        screen.cancel()
        ringAnswers.complete(Unit)
        runCurrent()

        assertEquals(Installation.Ended(InstallKeyResult.Paired), repository.installation.value)
        repository.installationSeen()
        assertNull(repository.installation.value)
    }

    @Test
    fun anImportCannotSwapTheKeyDuringAnInstall() = runTest {
        val vault = FakeKeyVault()
        val ringAnswers = CompletableDeferred<Unit>()
        core.onPair = { ringAnswers.await() }
        val repository = repository(vault)
        val install = launch { repository.installKey(confirmed) }
        runCurrent()

        assertEquals(ImportKeyResult.Busy, repository.importKey(confirmed, otherKey, replace = true))
        assertEquals(key, vault.load(serial), "still the key the ring is getting")

        ringAnswers.complete(Unit)
        install.join()
    }

    /** The vault says Interrupted when the Keystore is silent. That must not read as a dropped link. */
    @Test
    fun aSilentKeyStoreIsNotALinkProblem() = runTest {
        val silent = object : KeyVault by FakeKeyVault() {
            override suspend fun load(serial: String): String? = throw RingError.Interrupted("keystore")
        }

        assertIs<RingError.Internal>(assertIs<FindRingResult.Failed>(repository(silent).findRing()).error)
        val failed = assertIs<InstallKeyResult.Failed>(repository(silent).installKey(confirmed))
        assertIs<RingError.Internal>(failed.error)
        assertFalse(failed.ringMayHaveKey)
        assertEquals(0, core.pairCalls)
    }

    @Test
    fun aLinkThatCannotBeRememberedStopsBeforeTheRing() = runTest {
        val broken = object : PairedRingStore by store {
            override suspend fun save(ring: PairedRing, keyNeedsBackup: Boolean): Unit = error("disk full")
        }

        val failed = assertIs<InstallKeyResult.Failed>(repository(pairedRingStore = broken).installKey(confirmed))

        assertFalse(failed.ringMayHaveKey)
        assertEquals(0, core.pairCalls)
    }

    /** The JVM throws an Error, for example, when the native library doesn't load. */
    @Test
    fun anInstallThatBreaksDoesNotBlockTheNextOne() = runTest {
        core.onPair = { throw NotImplementedError("broken") }
        // Like the app's scope. The test's own would report the Error as a failed test.
        val repository = repository(scope = CoroutineScope(backgroundScope.coroutineContext + SupervisorJob()))
        assertFailsWith<Error> { repository.installKey(confirmed) }
        val ended = assertIs<Installation.Ended>(repository.installation.value)
        assertTrue(assertIs<InstallKeyResult.Failed>(ended.result).ringMayHaveKey)

        core.onPair = {}
        assertEquals(InstallKeyResult.Paired, repository.installKey(confirmed))
        repository.confirmBackup()
        assertNull(repository.installation.value, "backed up: nothing left to show")
    }

    @Test
    fun aScreenThatLeavesTakesBackOnlyItsOwnOffer() {
        val leaving = ticket.offer(otherKey)
        val next = ticket.offer(key)

        ticket.withdraw(leaving)
        assertEquals(key, ticket.peek())
        ticket.withdraw(next)
        assertNull(ticket.peek())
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
        assertFalse(assertIs<InstallKeyResult.Failed>(repository().installKey(confirmed)).ringMayHaveKey)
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
        assertEquals(serial, store.read().ring?.serial)
        assertTrue(transport.connectTargets.isEmpty())
        assertFalse(store.read().keyNeedsBackup, "an imported key is already backed up")
    }

    @Test
    fun aKeyTypedInGroupsAsTheBackupShowsItIsAccepted() = runTest {
        val vault = FakeKeyVault()
        val typed = key.chunked(4).joinToString(" ")

        assertEquals(true, repository(vault).isValidKey(typed))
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
    fun importingOverAnUnreadableKeyNeedsASecondYes() = runTest {
        val vault = UnreadableVault()

        assertEquals(ImportKeyResult.NeedsReplace, repository(vault).importKey(confirmed, key))
        assertFalse(vault.wasReplaced)

        assertIs<ImportKeyResult.Imported>(repository(vault).importKey(confirmed, key, replace = true))
        assertEquals(key, vault.load(serial))
        assertFalse(store.read().keyNeedsBackup, "an imported key is already backed up")
    }

    @Test
    fun nothingIsImportedWhileTheKeyStoreIsSilent() = runTest {
        val vault = FakeKeyVault()

        assertIs<ImportKeyResult.Failed>(repository(silent(vault)).importKey(confirmed, key))

        assertTrue(vault.serials.isEmpty(), "the entry may still be fine")
    }

    /** Settings that can't be read, or a native library that won't load: a result, never an exception. */
    @Test
    fun phoneProblemsNeverThrow() = runTest {
        val unreadable = object : PairedRingStore by store {
            override suspend fun read(): RingSettings = throw RingError.Internal("settings")
        }
        val brokenCore = object : RingCore by core {
            override suspend fun isValidKeyHex(hex: String): Boolean = throw RingError.Internal("panic")
        }

        assertNull(repository(pairedRingStore = unreadable).linkedRing())
        assertIs<KeyBackupResult.Failed>(repository(pairedRingStore = unreadable).offerBackup())
        assertNull(repository(realCore = brokenCore).isValidKey(key), "not checked is not the same as wrong")
        assertIs<ImportKeyResult.Failed>(repository(realCore = brokenCore).importKey(confirmed, key))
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

        store.save(PairedRing(serial, ring.peripheralId, now), keyNeedsBackup = false)
        assertIs<KeyBackupResult.Ready>(repository(FakeKeyVault(mapOf(serial to key))).offerBackup())
        assertEquals(key, ticket.peek())
        store.save(PairedRing(serial, ring.peripheralId, now), keyNeedsBackup = true)
        repository().confirmBackup()
        assertNull(ticket.peek())
        assertFalse(store.read().keyNeedsBackup)
        assertNotNull(repository(FakeKeyVault(mapOf(serial to key))).linkedRing())
    }

    /** "Pair ring" wasn't asked to show the key, so it only offers one that has no backup yet. */
    @Test
    fun aBackedUpKeyIsNeverOfferedUnasked() = runTest {
        val repository = repository(FakeKeyVault(mapOf(serial to key)))
        assertNull(repository.offerBackup(onlyIfDue = true), "no ring yet")

        store.save(PairedRing(serial, ring.peripheralId, now), keyNeedsBackup = false)
        assertNull(repository.offerBackup(onlyIfDue = true))
        assertNull(ticket.peek())

        store.save(PairedRing(serial, ring.peripheralId, now), keyNeedsBackup = true)
        assertIs<KeyBackupResult.Ready>(repository.offerBackup(onlyIfDue = true))
        assertEquals(key, ticket.peek())
    }

    /** A disk that fails once and recovers: the failed read is an answer, not a reason to assume a due backup. */
    @Test
    fun aSettingsReadThatFailsOnceOffersNoKey() = runTest {
        store.save(PairedRing(serial, ring.peripheralId, now), keyNeedsBackup = false)
        var reads = 0
        val flaky = object : PairedRingStore by store {
            override suspend fun read(): RingSettings =
                if (reads++ == 0) throw RingError.Internal("settings") else store.read()
        }
        val repository = repository(FakeKeyVault(mapOf(serial to key)), pairedRingStore = flaky)

        assertIs<KeyBackupResult.Failed>(repository.offerBackup(onlyIfDue = true))
        assertNull(ticket.peek())
        assertNull(repository.offerBackup(onlyIfDue = true), "the retry sees that nothing is due")
        assertNull(ticket.peek())
    }

    @Test
    fun nothingThatPrintsShowsTheKeyOrTheFullSerial() {
        ticket.offer(key)
        val printed = "$ticket $confirmed ${FindRingResult.Found(confirmed, StoredKey.None)}"

        assertFalse(key in printed)
        assertFalse(serial in printed)
        assertFalse(ring.peripheralId in printed)
        ticket.clear()
        assertNull(ticket.peek())
    }
}
