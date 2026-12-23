package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.ble.ConnectedRing
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.ble.toRingError
import emirkuljanin.one.ring.core.security.KeyBackupTicket
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.PairedRingStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Pairs this phone with the ring, and backs up or imports the ring's auth key (docs/product.md →
 * Pairing flow, ring-safety skill → Key lifecycle). Every call ends in a result, never an exception
 * (except cancellation).
 */
interface PairingRepository {
    /** The install that is running or has just ended, or null. A screen opened meanwhile picks it up here. */
    val installation: StateFlow<Installation?>

    /**
     * Connects to the nearest ring and reads its serial (**tier 0**: nothing changes on the ring),
     * then disconnects. The first connection is where the phone shows its own pairing dialog.
     */
    suspend fun findRing(): FindRingResult

    /** The ring this phone is linked to. No Bluetooth. Null if there is none, or the settings can't be read. */
    suspend fun linkedRing(): FoundRing?

    /**
     * Installs a key on the **factory-reset** [ring] the user confirmed. Hard stop: an agent never
     * runs this against the real ring without the owner (ADR 0004).
     *
     * @param replaceUnreadable the user agreed to lose a stored key this phone can't read. A key that can be read
     *   is never replaced: it's installed again.
     */
    suspend fun installKey(ring: FoundRing, replaceUnreadable: Boolean = false): InstallKeyResult

    /** The user has seen how the last install ended: clears [installation]. */
    fun installationSeen()

    /** Whether [keyHex] looks like a ring key, checked before an import connects. Null if it couldn't be checked. */
    suspend fun isValidKey(keyHex: String): Boolean?

    /**
     * Stores a backed-up key for [ring] on this phone: after a reinstall, or on the second phone.
     * Sends nothing to the ring. A different stored key is only overwritten with [replace].
     */
    suspend fun importKey(ring: FoundRing, keyHex: String, replace: Boolean = false): ImportKeyResult

    /**
     * Puts the linked ring's key on offer in the `KeyBackupTicket`.
     *
     * @param onlyIfDue for a screen that wasn't asked to show the key: null, and no offer, unless an installed
     *   key still waits for its first backup. That survives a failed pairing and a restart.
     */
    suspend fun offerBackup(onlyIfDue: Boolean = false): KeyBackupResult?

    /** "I've saved it": withdraws the key and ends the reminder. */
    suspend fun confirmBackup()
}

/**
 * [PairingRepository] over the **real** core.
 *
 * Store-first (ring-safety skill): the key is in [keyVault], read back and compared, before the
 * ring hears of it. Whatever happens afterwards, the only copy can't be lost. An existing key is
 * reused. Only one that can't be read is replaced by a new one, and only after the user agreed.
 *
 * @param scope app-scoped: once started, [installKey] finishes even if the user leaves the screen.
 */
@OptIn(ExperimentalTime::class)
class DefaultPairingRepository(
    private val realCore: RingCore,
    private val connector: RingConnector,
    keyVault: KeyVault,
    private val pairedRingStore: PairedRingStore,
    private val ticket: KeyBackupTicket,
    private val isDemo: suspend () -> Boolean,
    private val clock: Clock,
    private val scope: CoroutineScope,
) : PairingRepository {
    private val keys = RingKeys(keyVault)

    /** Held while a key is being installed or imported: never both. */
    private val keyLock = Mutex()

    private val _installation = MutableStateFlow<Installation?>(null)
    override val installation: StateFlow<Installation?> = _installation.asStateFlow()

    override suspend fun findRing(): FindRingResult {
        if (isDemo()) return FindRingResult.Demo
        return guarded(FindRingResult::Failed) {
            connector.withRing(RingTarget.Nearby) { link ->
                val serial = realCore.readSerial(link)
                FindRingResult.Found(FoundRing(serial, link.peripheralId), keys.state(serial))
            } ?: FindRingResult.Busy
        }
    }

    override suspend fun linkedRing(): FoundRing? = guarded({ null }) {
        pairedRingStore.read().ring?.let { FoundRing(it.serial, it.peripheralId) }
    }

    override suspend fun installKey(ring: FoundRing, replaceUnreadable: Boolean): InstallKeyResult {
        if (isDemo()) return InstallKeyResult.Demo
        val previous = _installation.value
        if (previous == Installation.Running || !_installation.compareAndSet(previous, Installation.Running)) {
            return InstallKeyResult.Busy
        }
        return scope.async {
            var sent = false
            var result: InstallKeyResult? = null
            try {
                guarded({ InstallKeyResult.Failed(it, ringMayHaveKey = sent) }) {
                    connector.withRing(RingTarget.Remembered(ring.peripheralId)) { link ->
                        keyLock.withLock { install(link, ring, replaceUnreadable) { sent = true } }
                    } ?: InstallKeyResult.Busy
                }.also { result = it }
            } finally {
                // Also after an Error or a cancellation, or every later install would be "busy".
                val stopped = InstallKeyResult.Failed(RingError.Internal("the install stopped"), ringMayHaveKey = sent)
                _installation.value = Installation.Ended(result ?: stopped)
            }
        }.await()
    }

    /** The order here is the safety rule: serial check → key stored and verified → reminder stored → ring. */
    private suspend fun install(
        link: ConnectedRing,
        confirmed: FoundRing,
        replaceUnreadable: Boolean,
        onSending: () -> Unit,
    ): InstallKeyResult {
        val serial = realCore.readSerial(link)
        if (serial != confirmed.serial) return InstallKeyResult.DifferentRing
        // Checked again, because it may have changed since the user was asked.
        val stored = keys.state(serial)
        if (stored == StoredKey.Unreadable && !replaceUnreadable) return InstallKeyResult.KeyUnreadable
        // Only ever a local variable (ring-safety skill).
        val readable = if (stored == StoredKey.Unreadable) null else keys.load(serial)
        val key = readable ?: realCore.mintKeyHex().also { keys.storeVerified(serial, it) }
        pairedRingStore.save(PairedRing(serial, link.peripheralId, clock.now()), keyNeedsBackup = true)
        onSending()
        realCore.pair(link, existingKeyHex = key)
        return InstallKeyResult.Paired
    }

    override fun installationSeen() {
        _installation.update { if (it is Installation.Ended) null else it }
    }

    override suspend fun isValidKey(keyHex: String): Boolean? =
        guarded({ null }) { realCore.isValidKeyHex(keyHex.withoutSpaces()) }

    override suspend fun importKey(ring: FoundRing, keyHex: String, replace: Boolean): ImportKeyResult {
        if (!keyLock.tryLock()) return ImportKeyResult.Busy
        return try {
            guarded(ImportKeyResult::Failed) { import(ring, keyHex.withoutSpaces(), replace) }
        } finally {
            keyLock.unlock()
        }
    }

    private suspend fun import(ring: FoundRing, key: String, replace: Boolean): ImportKeyResult = when {
        !realCore.isValidKeyHex(key) -> ImportKeyResult.InvalidKey

        !replace && keys.wouldReplace(ring.serial, key) -> ImportKeyResult.NeedsReplace

        else -> {
            keys.storeVerified(ring.serial, key)
            // It came from a backup, so it needs no new one.
            pairedRingStore.save(PairedRing(ring.serial, ring.peripheralId, clock.now()), keyNeedsBackup = false)
            ImportKeyResult.Imported(ring.serialTail)
        }
    }

    override suspend fun offerBackup(onlyIfDue: Boolean): KeyBackupResult? = guarded(KeyBackupResult::Failed) {
        // One read for both: a reminder that is only assumed must never put a key on screen.
        val settings = pairedRingStore.read()
        if (onlyIfDue && !settings.keyNeedsBackup) return@guarded null
        val key = settings.ring?.let { keys.load(it.serial) }
        if (key == null) KeyBackupResult.NoKey else KeyBackupResult.Ready(ticket.offer(key))
    }

    override suspend fun confirmBackup() {
        ticket.clear()
        // A paired ring only leads to the backup, so that news is dealt with too.
        _installation.update { if (it == Installation.Ended(InstallKeyResult.Paired)) null else it }
        // If the write fails, the reminder simply comes back.
        guarded({ }) { pairedRingStore.confirmKeyBackup() }
    }
}

/** The phone's side of the key: what is stored, and storing it safely. */
private class RingKeys(private val vault: KeyVault) {
    suspend fun load(serial: String): String? = phoneSide { vault.load(serial) }

    suspend fun state(serial: String): StoredKey = try {
        if (load(serial) == null) StoredKey.None else StoredKey.Present
    } catch (_: RingError.Failed) { // KeyVault's "there is an entry, but it can't be read"
        StoredKey.Unreadable
    }

    /** A key that can't be read counts as a different one. */
    suspend fun wouldReplace(serial: String, key: String): Boolean = try {
        load(serial)?.equals(key, ignoreCase = true) == false
    } catch (_: RingError.Failed) {
        true
    }

    /** Reads the key back: a vault that silently failed must stop the flow before the ring is touched. */
    suspend fun storeVerified(serial: String, key: String) {
        phoneSide { vault.store(serial, key) }
        if (load(serial) != key) throw RingError.Failed("the phone didn't keep the key")
    }

    /** `Interrupted` means a dropped link everywhere else: a silent key store must not read as one. */
    private suspend fun <T> phoneSide(block: suspend () -> T): T = try {
        block()
    } catch (_: RingError.Interrupted) {
        throw RingError.Internal("the phone's key storage didn't respond")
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
