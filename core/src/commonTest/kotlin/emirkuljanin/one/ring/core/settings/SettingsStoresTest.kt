package emirkuljanin.one.ring.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class SettingsStoresTest {
    private val ring = PairedRing("FAKE00001234", "00:11:22:33:44:55", Instant.fromEpochSeconds(1_799_000_000))

    /**
     * The real files, in a fresh temp directory (DataStore allows one instance per file).
     * One write only: on a Windows host, DataStore's JVM storage can't replace an existing file
     * (`File.renameTo`), which Android and iOS can. Repeated writes are covered in memory below.
     */
    @Test
    fun pairedRingRoundTripsThroughTheSettingsFile() = runTest {
        val dir = Path(SystemTemporaryDirectory, "settings-test-${Random.nextLong().toULong()}")
        SystemFileSystem.createDirectories(dir)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val stores = SettingsStores(dir.toString(), scope)
            assertNull(stores.pairedRing.current())

            stores.pairedRing.save(ring, keyNeedsBackup = false)

            assertEquals(ring, stores.pairedRing.current())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun pairedRingPrintsRedacted() {
        val printed = ring.toString()
        assertFalse("FAKE0000" in printed, printed)
        assertFalse("00:11:22:33" in printed, printed)
    }

    @Test
    fun demoOverrideCanBeSetAndCleared() = runTest {
        val store = DataStorePairedRingStore(MemoryDataStore())
        assertNull(store.demoOverride.first())

        store.setDemoOverride(false)
        assertEquals(false, store.demoOverride.first())

        store.setDemoOverride(null)
        assertNull(store.demoOverride.first())
    }

    @Test
    fun theBackupReminderIsSavedWithTheRingUntilItIsConfirmed() = runTest {
        val store = DataStorePairedRingStore(MemoryDataStore())
        assertFalse(store.keyNeedsBackup.first())

        store.save(ring, keyNeedsBackup = true)
        assertTrue(store.keyNeedsBackup.first())

        store.confirmKeyBackup()
        assertFalse(store.keyNeedsBackup.first())
        assertEquals(ring, store.current())
    }

    @Test
    fun savingAgainReplacesThePairedRing() = runTest {
        val store = DataStorePairedRingStore(MemoryDataStore())
        store.save(ring, keyNeedsBackup = false)

        val repaired = ring.copy(peripheralId = "AA:BB:CC:DD:EE:FF")
        store.save(repaired, keyNeedsBackup = false)

        assertEquals(repaired, store.current())
    }

    @Test
    fun syncStatusKeepsTheLastRecord() = runTest {
        val store = DataStoreSyncStatusStore(MemoryDataStore())
        assertNull(store.last.first())

        store.record(SyncRecord(Instant.fromEpochSeconds(1), "Background", "Skipped: demo data"))
        val latest = SyncRecord(Instant.fromEpochSeconds(2), "Manual", "Synced 12 events")
        store.record(latest)

        assertEquals(latest, store.last.first())
    }

    /** DataStore semantics without the file: enough to test the stores' own mapping. */
    private class MemoryDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }
}
