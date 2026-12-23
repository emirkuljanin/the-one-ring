package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.data.FindRingResult
import emirkuljanin.one.ring.core.data.FoundRing
import emirkuljanin.one.ring.core.data.ImportKeyResult
import emirkuljanin.one.ring.core.data.InstallKeyResult
import emirkuljanin.one.ring.core.data.Installation
import emirkuljanin.one.ring.core.data.KeyBackupResult
import emirkuljanin.one.ring.core.data.PairingRepository
import emirkuljanin.one.ring.core.data.StoredKey
import emirkuljanin.one.ring.core.security.KeyOffer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

/** [PairingRepository] with scripted results. It records calls, but never a key. */
class FakePairingRepository(
    var found: FindRingResult = FindRingResult.Found(RING, StoredKey.None),
    var installed: InstallKeyResult = InstallKeyResult.Paired,
    var imported: ImportKeyResult = ImportKeyResult.Imported(RING.serialTail),
    var backup: KeyBackupResult = KeyBackupResult.Ready(KeyOffer()),
    var linked: FoundRing? = null,
    var validKey: Boolean? = true,
) : PairingRepository {
    override val installation = MutableStateFlow<Installation?>(null)

    /** Whether an installed key still waits for its first backup. */
    var backupDue = false

    /** When set, [offerBackup] suspends until it completes. */
    var backupGate: CompletableDeferred<Unit>? = null
    var findCalls = 0
        private set

    /** Every install as (ring, replaceUnreadable). */
    val installCalls = mutableListOf<Pair<FoundRing, Boolean>>()

    /** Every import as (ring, replace). */
    val importCalls = mutableListOf<Pair<FoundRing, Boolean>>()

    override suspend fun findRing(): FindRingResult {
        findCalls++
        return found
    }

    override suspend fun linkedRing(): FoundRing? = linked

    override suspend fun installKey(ring: FoundRing, replaceUnreadable: Boolean): InstallKeyResult {
        installCalls += ring to replaceUnreadable
        installation.value = Installation.Ended(installed)
        return installed
    }

    override fun installationSeen() {
        installation.value = null
    }

    override suspend fun isValidKey(keyHex: String): Boolean? = validKey

    override suspend fun importKey(ring: FoundRing, keyHex: String, replace: Boolean): ImportKeyResult {
        importCalls += ring to replace
        return if (replace) ImportKeyResult.Imported(ring.serialTail) else imported
    }

    override suspend fun offerBackup(onlyIfDue: Boolean): KeyBackupResult? {
        backupGate?.await()
        return backup.takeIf { backupDue || !onlyIfDue }
    }

    override suspend fun confirmBackup() {
        backupDue = false
    }

    companion object {
        val RING = FoundRing("FAKE00001234", "00:11:22:33:44:55")
    }
}
