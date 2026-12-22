package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.data.ConnectionTestResult
import emirkuljanin.one.ring.core.data.ConnectionTester
import emirkuljanin.one.ring.core.data.SyncCoordinator
import emirkuljanin.one.ring.core.data.SyncOutcome
import emirkuljanin.one.ring.core.data.SyncState
import emirkuljanin.one.ring.core.data.SyncTrigger
import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.PairedRingStore
import emirkuljanin.one.ring.core.settings.SyncRecord
import emirkuljanin.one.ring.core.settings.SyncStatusStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** In-memory [KeyVault]. Tests use only [FakeRingCore.SYNTHETIC_KEY]. */
class FakeKeyVault(initial: Map<String, String> = emptyMap()) : KeyVault {
    private val keys = initial.toMutableMap()

    /** Serials that have a stored key (never the keys themselves). */
    val serials: Set<String> get() = keys.keys

    override suspend fun store(serial: String, keyHex: String) {
        keys[serial] = keyHex
    }

    override suspend fun load(serial: String): String? = keys[serial]

    override suspend fun delete(serial: String) {
        keys.remove(serial)
    }

    override fun toString(): String = "FakeKeyVault(serials=${keys.keys})"
}

/** In-memory [PairedRingStore]. */
class FakePairedRingStore(
    ring: PairedRing? = null,
    demoOverride: Boolean? = null,
    keyNeedsBackup: Boolean = false,
) : PairedRingStore {
    private val ringFlow = MutableStateFlow(ring)
    private val demoFlow = MutableStateFlow(demoOverride)

    override val pairedRing: Flow<PairedRing?> = ringFlow
    override val demoOverride: Flow<Boolean?> = demoFlow
    private val backupFlow = MutableStateFlow(keyNeedsBackup)
    override val keyNeedsBackup: Flow<Boolean> = backupFlow

    override suspend fun save(ring: PairedRing, keyNeedsBackup: Boolean) {
        ringFlow.value = ring
        backupFlow.value = keyNeedsBackup
    }

    override suspend fun confirmKeyBackup() {
        backupFlow.value = false
    }

    override suspend fun setDemoOverride(on: Boolean?) {
        demoFlow.value = on
    }
}

/** In-memory [SyncStatusStore] that keeps every record. */
class FakeSyncStatusStore : SyncStatusStore {
    val records = mutableListOf<SyncRecord>()
    private val lastFlow = MutableStateFlow<SyncRecord?>(null)

    override val last: Flow<SyncRecord?> = lastFlow

    override suspend fun record(record: SyncRecord) {
        records += record
        lastFlow.value = record
    }
}

/** [SyncCoordinator] for UI tests: returns [outcome] and lets tests drive [state] directly. */
class FakeSyncCoordinator(
    var outcome: SyncOutcome = SyncOutcome.Success(inserted = 10, eventsSynced = 12),
    initial: SyncState = SyncState(),
) : SyncCoordinator {
    val mutableState = MutableStateFlow(initial)
    override val state: StateFlow<SyncState> = mutableState
    val triggers = mutableListOf<SyncTrigger>()

    override suspend fun syncNow(trigger: SyncTrigger): SyncOutcome {
        triggers += trigger
        mutableState.value = mutableState.value.copy(lastOutcome = outcome)
        return outcome
    }
}

/** [BlePermissions] that answers [result] and counts the requests. */
class FakeBlePermissions(var result: PermissionResult = PermissionResult.Granted) : BlePermissions {
    var requests = 0
        private set

    override suspend fun ensureGranted(): PermissionResult {
        requests++
        return result
    }
}

/** [ConnectionTester] that returns [result] and counts the runs. */
class FakeConnectionTester(var result: ConnectionTestResult = ConnectionTestResult.Connected("…1234")) :
    ConnectionTester {
    var runs = 0
        private set

    override suspend fun run(): ConnectionTestResult {
        runs++
        return result
    }
}
