package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.ConnectedRing
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.ble.toRingError
import emirkuljanin.one.ring.core.security.KeyBackupReason
import emirkuljanin.one.ring.core.security.KeyBackupTicket
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.security.redactSerial
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.PairedRingStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Pairs this phone with the ring, and backs up or imports the ring's auth key (docs/product.md →
 * Pairing flow, ring-safety skill → Key lifecycle). Every call ends in a result, never an exception
 * (except cancellation).
 */
interface PairingRepository {
    /**
     * Connects to the nearest ring and reads its serial (**tier 0**: nothing changes on the ring),
     * then disconnects. The first connection is where the phone shows its own pairing dialog.
     */
    suspend fun findRing(): FindRingResult

    /** The ring this phone is already linked to, or null. No Bluetooth. */
    suspend fun linkedRing(): FoundRing?

    /**
     * Installs a key on the **factory-reset** [ring] the user confirmed. Hard stop: an agent never
     * runs this against the real ring without the owner (ADR 0004).
     */
    suspend fun installKey(ring: FoundRing): InstallKeyResult

    /** Whether [keyHex] looks like a ring key, checked before anything connects for an import. */
    suspend fun isValidKey(keyHex: String): Boolean

    /**
     * Stores a backed-up key for [ring] on this phone: after a reinstall, or on the second phone.
     * Sends nothing to the ring. A different stored key is only overwritten with [replace].
     */
    suspend fun importKey(ring: FoundRing, keyHex: String, replace: Boolean = false): ImportKeyResult

    /** Puts the linked ring's key on offer in the `KeyBackupTicket`, for "Back up ring key". */
    suspend fun offerBackup(): KeyBackupResult
}

/**
 * [PairingRepository] over the **real** core.
 *
 * Store-first (ring-safety skill): the key is in [keyVault], read back and compared, before the
 * ring hears of it. Whatever happens afterwards, the only copy can't be lost. An existing key is
 * reused, never replaced by a new one.
 *
 * @param scope app-scoped: once started, [installKey] finishes even if the user leaves the screen.
 */
@OptIn(ExperimentalTime::class)
class DefaultPairingRepository(
    private val realCore: RingCore,
    private val connector: RingConnector,
    private val keyVault: KeyVault,
    private val pairedRingStore: PairedRingStore,
    private val ticket: KeyBackupTicket,
    private val isDemo: () -> Boolean,
    private val clock: Clock,
    private val scope: CoroutineScope,
) : PairingRepository {
    override suspend fun findRing(): FindRingResult {
        if (isDemo()) return FindRingResult.Demo
        return guarded(FindRingResult::Failed) {
            connector.withRing(RingTarget.Nearby) { link ->
                val serial = realCore.readSerial(link)
                FindRingResult.Found(FoundRing(serial, link.peripheralId, storedKey(serial)))
            } ?: FindRingResult.Busy
        }
    }

    override suspend fun linkedRing(): FoundRing? = pairedRingStore.current()?.let { ring ->
        val storedKey = guarded({ StoredKey.Unreadable }) { storedKey(ring.serial) }
        FoundRing(ring.serial, ring.peripheralId, storedKey)
    }

    override suspend fun installKey(ring: FoundRing): InstallKeyResult {
        if (isDemo()) return InstallKeyResult.Demo
        return scope.async {
            var keySaved = false
            guarded({ InstallKeyResult.Failed(it, keySaved) }) {
                connector.withRing(RingTarget.Remembered(ring.peripheralId)) { link ->
                    install(link, ring) { keySaved = true }
                } ?: InstallKeyResult.Busy
            }
        }.await()
    }

    /** The order here is the safety rule: serial check → key stored and verified → ring. */
    private suspend fun install(link: ConnectedRing, confirmed: FoundRing, onKeySaved: () -> Unit): InstallKeyResult {
        val serial = realCore.readSerial(link)
        if (serial != confirmed.serial) return InstallKeyResult.DifferentRing
        if (storedKey(serial) == StoredKey.Unreadable) return InstallKeyResult.KeyUnreadable
        // Only ever a local variable (ring-safety skill).
        val key = keyVault.load(serial) ?: realCore.mintKeyHex().also { storeVerified(serial, it) }
        onKeySaved()
        pairedRingStore.save(PairedRing(serial, link.peripheralId, clock.now()))
        realCore.pair(link, existingKeyHex = key)
        ticket.offer(key, KeyBackupReason.JustPaired)
        return InstallKeyResult.Paired(redactSerial(serial))
    }

    override suspend fun isValidKey(keyHex: String): Boolean = realCore.isValidKeyHex(keyHex.withoutSpaces())

    override suspend fun importKey(ring: FoundRing, keyHex: String, replace: Boolean): ImportKeyResult =
        guarded(ImportKeyResult::Failed) {
            val key = keyHex.withoutSpaces()
            when {
                !isValidKey(key) -> ImportKeyResult.InvalidKey

                !replace && wouldReplace(ring.serial, key) -> ImportKeyResult.NeedsReplace

                else -> {
                    storeVerified(ring.serial, key)
                    pairedRingStore.save(PairedRing(ring.serial, ring.peripheralId, clock.now()))
                    ImportKeyResult.Imported(ring.serialTail)
                }
            }
        }

    override suspend fun offerBackup(): KeyBackupResult = guarded(KeyBackupResult::Failed) {
        val key = pairedRingStore.current()?.let { keyVault.load(it.serial) }
        if (key == null) {
            KeyBackupResult.NoKey
        } else {
            // A key that was just installed keeps its reason: it still needs the first backup.
            ticket.offer(key, ticket.pending.value ?: KeyBackupReason.OnRequest)
            KeyBackupResult.Ready
        }
    }

    private suspend fun storedKey(serial: String): StoredKey = try {
        if (keyVault.load(serial) == null) StoredKey.None else StoredKey.Present
    } catch (_: RingError.Failed) { // KeyVault's "there is an entry, but it can't be read"
        StoredKey.Unreadable
    }

    private suspend fun wouldReplace(serial: String, key: String): Boolean = when (storedKey(serial)) {
        StoredKey.None -> false
        StoredKey.Present -> !keyVault.load(serial).equals(key, ignoreCase = true)
        StoredKey.Unreadable -> true
    }

    /** Reads the key back: a vault that silently failed must stop the flow before the ring is touched. */
    private suspend fun storeVerified(serial: String, key: String) {
        keyVault.store(serial, key)
        if (keyVault.load(serial) != key) throw RingError.Failed("the phone didn't keep the key")
    }
}

/** The backup screen shows the key in groups of four, so it may be typed that way too. */
private fun String.withoutSpaces(): String = filterNot { it.isWhitespace() }

@Suppress("TooGenericExceptionCaught") // the last line of defence, like SyncCoordinator.runSync
private suspend fun <T> guarded(failed: (RingError) -> T, block: suspend () -> T): T = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: TransportError) {
    failed(e.toRingError())
} catch (e: RingError) {
    failed(e)
} catch (e: Exception) {
    // A fixed message with the type only: an unexpected message could carry a path.
    failed(RingError.Internal("unexpected error (${e::class.simpleName ?: "unknown"})"))
}
