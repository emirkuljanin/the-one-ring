package emirkuljanin.one.ring.core.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import emirkuljanin.one.ring.core.Measurements
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.domain.model.Sex
import emirkuljanin.one.ring.core.settings.SyncRunResult.Kind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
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
            assertNull(stores.pairedRing.read().ring)

            stores.pairedRing.save(ring, keyNeedsBackup = false)

            assertEquals(ring, stores.pairedRing.read().ring)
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
        assertNull(store.read().demoOverride)

        store.setDemoOverride(false)
        assertEquals(false, store.read().demoOverride)

        store.setDemoOverride(null)
        assertNull(store.read().demoOverride)
    }

    @Test
    fun theBackupReminderIsSavedWithTheRingUntilItIsConfirmed() = runTest {
        val store = DataStorePairedRingStore(MemoryDataStore())
        assertFalse(store.read().keyNeedsBackup)

        store.save(ring, keyNeedsBackup = true)
        assertTrue(store.read().keyNeedsBackup)

        store.confirmKeyBackup()
        assertFalse(store.read().keyNeedsBackup)
        assertEquals(ring, store.read().ring)
    }

    @Test
    fun stepDataBelongsToTheLinkedRing() = runTest {
        val store = DataStorePairedRingStore(MemoryDataStore())
        val measurements = Measurements(heartRateOn = true, spo2On = true)
        val attempt = MeasurementSwitch(on = true, at = Instant.fromEpochSeconds(1_800_000_000))
        store.save(ring, keyNeedsBackup = false)
        store.saveMeasurements(ring.serial, measurements)
        val before = store.read()

        store.saveStepData("FAKE99999999", on = true)
        assertFalse(store.saveStepDataAttempt("FAKE99999999", on = true, attempt.at))
        assertEquals(before, store.read(), "that was another ring")

        store.saveStepData(ring.serial, on = null)
        assertEquals(before.copy(stepDataAsked = true), store.read(), "it didn't say")

        assertTrue(store.saveStepDataAttempt(ring.serial, attempt.on, attempt.at))
        assertEquals(attempt, store.read().lastStepDataSwitch)
        store.saveStepData(ring.serial, on = true, confirmsSwitch = true)
        val confirmed = attempt.copy(confirmed = true)
        val on = before.copy(stepDataOn = true, stepDataAsked = true, lastStepDataSwitch = confirmed)
        assertEquals(on, store.read(), "the measurements and their record stay as they were")

        store.saveStepData(ring.serial, on = null)
        assertEquals(on, store.read(), "an earlier answer stays")
        store.forgetMeasurements(ring.serial)
        assertEquals(true, store.read().stepDataOn, "a live measurement doesn't touch it")

        store.save(ring, keyNeedsBackup = false)
        assertEquals(RingSettings(ring, lastStepDataSwitch = confirmed), store.read(), "only the record")
        store.save(ring.copy(serial = "FAKE99999999"), keyNeedsBackup = false)
        assertNull(store.read().lastStepDataSwitch, "another ring starts without one")
    }

    @Test
    fun measurementsBelongToTheLinkedRing() = runTest {
        val store = DataStorePairedRingStore(MemoryDataStore())
        val on = Measurements(heartRateOn = true, spo2On = true)
        store.save(ring, keyNeedsBackup = true)
        assertNull(store.read().measurements)

        store.saveMeasurements("FAKE99999999", on)
        assertFalse(store.saveSwitchAttempt("FAKE99999999", on = true, Instant.fromEpochSeconds(1)))
        assertEquals(RingSettings(ring, keyNeedsBackup = true), store.read(), "that was another ring")

        store.saveMeasurements(ring.serial, null)
        assertEquals(RingSettings(ring, null, true, measurementsAsked = true), store.read(), "it didn't say")

        val attempt = MeasurementSwitch(on = true, at = Instant.fromEpochSeconds(1_800_000_000))
        val enabled = attempt.copy(confirmed = true)
        assertTrue(store.saveSwitchAttempt(ring.serial, attempt.on, attempt.at))
        assertEquals(attempt, store.read().lastSwitch)
        store.saveMeasurements(ring.serial, on, confirmsSwitch = true)
        assertEquals(RingSettings(ring, null, true, on, true, enabled), store.read())

        val off = Measurements(heartRateOn = false, spo2On = true)
        store.saveMeasurements(ring.serial, off)
        assertEquals(off, store.read().measurements)
        assertEquals(enabled, store.read().lastSwitch, "only asking keeps the record")
        store.saveMeasurements(ring.serial, null)
        assertEquals(off, store.read().measurements, "an earlier answer stays")

        val leftLive = off.copy(heartRateLeftLive = true)
        store.saveMeasurements(ring.serial, leftLive)
        assertEquals(leftLive, store.read().measurements)
        store.saveMeasurements(ring.serial, off)
        assertEquals(off, store.read().measurements, "it was put back")
        store.saveMeasurements(ring.serial, leftLive)

        store.forgetMeasurements("FAKE99999999")
        assertEquals(leftLive, store.read().measurements, "that was another ring")
        store.forgetMeasurements(ring.serial)
        assertEquals(RingSettings(ring, null, true, lastSwitch = enabled), store.read(), "as if it was never asked")

        store.saveSwitchAttempt(ring.serial, on = false, attempt.at)
        assertEquals(attempt.copy(on = false), store.read().lastSwitch, "a new attempt isn't confirmed yet")

        store.save(ring, keyNeedsBackup = false)
        assertEquals(
            RingSettings(ring, lastSwitch = attempt.copy(on = false)),
            store.read(),
            "importing its key again keeps only the record",
        )

        val other = ring.copy(serial = "FAKE99999999")
        store.save(other, keyNeedsBackup = false)
        assertEquals(RingSettings(other), store.read(), "another ring has no record")
    }

    @Test
    fun savingAgainReplacesThePairedRing() = runTest {
        val store = DataStorePairedRingStore(MemoryDataStore())
        store.save(ring, keyNeedsBackup = false)

        val repaired = ring.copy(peripheralId = "AA:BB:CC:DD:EE:FF")
        store.save(repaired, keyNeedsBackup = false)

        assertEquals(repaired, store.read().ring)
    }

    @Test
    fun userDetailsAreKeptUntilTheyAreCleared() = runTest {
        val store = DataStoreUserDetailsStore(MemoryDataStore())
        assertNull(store.read())

        val details = UserDetails(Sex.Unspecified, birthYear = 1985, weightKg = 72.5)
        store.save(details)
        assertEquals(details, store.read())
        assertEquals(details, store.details.first())

        store.clear()
        assertNull(store.read())
    }

    @Test
    fun userDetailsPrintNothingPersonal() {
        val details = UserDetails(Sex.Female, birthYear = 1985, weightKg = 72.5)

        assertEquals("UserDetails(redacted)", "$details")
        assertEquals("Person(redacted)", "${details.personIn(2026)}")
    }

    @Test
    fun syncStatusKeepsTheLastRecord() = runTest {
        val store = DataStoreSyncStatusStore(MemoryDataStore())
        assertNull(store.last.first())

        store.record(SyncRecord(Instant.fromEpochSeconds(1), SyncTrigger.Background, SyncRunResult(Kind.SkippedDemo)))
        val latest =
            SyncRecord(Instant.fromEpochSeconds(2), SyncTrigger.Manual, SyncRunResult(Kind.Synced, events = 12))
        store.record(latest)

        assertEquals(latest, store.last.first())

        val failed = SyncRecord(latest.at, SyncTrigger.AppOpened, SyncRunResult(Kind.Failed, detail = "synthetic"))
        store.record(failed)
        assertEquals(failed, store.last.first())
    }

    @Test
    fun backgroundRunsAreKeptApartAndAFailedOneOutlivesTheNext() = runTest {
        val store = DataStoreSyncStatusStore(MemoryDataStore())
        fun run(at: Long, trigger: SyncTrigger, kind: Kind) =
            SyncRecord(Instant.fromEpochSeconds(at), trigger, SyncRunResult(kind, detail = "synthetic"))
        store.record(run(1, SyncTrigger.Manual, Kind.Failed))
        assertNull(store.lastBackground.first())
        assertNull(store.lastFailedBackground.first())

        val failed = run(2, SyncTrigger.Background, Kind.Failed)
        store.record(failed)
        assertEquals(failed, store.lastBackground.first())
        assertEquals(failed, store.lastFailedBackground.first())

        val retry = run(3, SyncTrigger.Background, Kind.Synced)
        store.record(retry)
        store.record(run(4, SyncTrigger.AppOpened, Kind.Failed))
        assertEquals(retry, store.lastBackground.first())
        assertEquals(failed, store.lastFailedBackground.first())

        store.record(run(5, SyncTrigger.Background, Kind.SkippedBusy))
        assertEquals(failed, store.lastFailedBackground.first(), "a skipped run didn't fail")
        val noPermission = run(6, SyncTrigger.Background, Kind.PermissionMissing)
        store.record(noPermission)
        assertEquals(noPermission, store.lastFailedBackground.first())
    }

    /** Both phones keep records under these names, so a renamed one would lose them. */
    @Test
    fun whatAnOlderVersionSavedAboutTheSwitchesIsStillThere() = runTest {
        val older = MemoryDataStore()
        older.edit {
            it[stringPreferencesKey("serial")] = "TEST0000"
            it[stringPreferencesKey("peripheral_id")] = "00:00:00:00:00:01"
            it[longPreferencesKey("paired_at_unix")] = 5
            it[booleanPreferencesKey("measurement_switch_on")] = true
            it[longPreferencesKey("measurement_switch_at_unix")] = 7
            it[booleanPreferencesKey("measurement_switch_confirmed")] = true
            it[booleanPreferencesKey("step_data_switch_on")] = false
            it[longPreferencesKey("step_data_switch_at_unix")] = 8
        }
        val settings = DataStorePairedRingStore(older).settings.first()
        assertEquals(MeasurementSwitch(true, Instant.fromEpochSeconds(7), confirmed = true), settings.lastSwitch)
        assertEquals(
            MeasurementSwitch(false, Instant.fromEpochSeconds(8), confirmed = false),
            settings.lastStepDataSwitch,
        )
    }

    /** The versions before the background lines kept only the last run. */
    @Test
    fun aBackgroundRunFromAnOlderVersionIsStillTheLastOne() = runTest {
        val older = MemoryDataStore()
        older.edit {
            it[longPreferencesKey("last_at_unix")] = 7
            it[stringPreferencesKey("last_trigger")] = "Background"
            it[stringPreferencesKey("last_result")] = "Synced"
        }
        val store = DataStoreSyncStatusStore(older)
        val run = assertNotNull(store.lastBackground.first())
        assertEquals(7, run.at.epochSeconds)
        assertEquals(store.last.first(), run)

        // Opening the app after the update replaces the last run, but not the last background one.
        store.record(SyncRecord(Instant.fromEpochSeconds(8), SyncTrigger.AppOpened, SyncRunResult(Kind.Synced)))
        assertEquals(run, store.lastBackground.first())
    }

    @Test
    fun aManualRunFromAnOlderVersionIsNoBackgroundRun() = runTest {
        val older = MemoryDataStore()
        older.edit {
            it[longPreferencesKey("last_at_unix")] = 7
            it[stringPreferencesKey("last_trigger")] = "Manual"
            it[stringPreferencesKey("last_result")] = "Synced"
        }
        assertNull(DataStoreSyncStatusStore(older).lastBackground.first())
    }

    /** Before the translations, a record held English texts. */
    @Test
    fun aSyncRecordFromAnOlderVersionIsSkipped() = runTest {
        val disk = MemoryDataStore()
        disk.edit {
            it[longPreferencesKey("last_at_unix")] = 1
            it[stringPreferencesKey("last_trigger")] = "Manual"
            it[stringPreferencesKey("last_outcome")] = "Synced 12 events"
            it[longPreferencesKey("last_ring_sync_unix")] = 1
        }
        val store = DataStoreSyncStatusStore(disk)

        assertNull(store.last.first())
        assertEquals(
            Instant.fromEpochSeconds(1),
            store.lastRingSyncAt.first(),
            "so opening the app needs no extra sync",
        )
    }

    @Test
    fun theLastFinishedRingSyncOutlivesLaterFailures() = runTest {
        val store = DataStoreSyncStatusStore(MemoryDataStore())
        assertNull(store.lastRingSyncAt.first())

        val finished = SyncRecord(
            Instant.fromEpochSeconds(1),
            SyncTrigger.Manual,
            SyncRunResult(Kind.Synced, events = 12),
            ringSynced = true,
        )
        store.record(finished)
        assertEquals(finished, store.last.first())
        store.record(SyncRecord(finished.at, SyncTrigger.AppOpened, SyncRunResult(Kind.Failed))) // in the same second

        assertEquals(finished.at, store.lastRingSyncAt.first())
        assertEquals(false, store.last.first()?.ringSynced)
    }

    @Test
    fun backgroundWakesKeepTheLastRequestAndTheLastRunApart() = runTest {
        val disk = MemoryDataStore()
        val store = DataStoreBackgroundWakeStore(disk)
        assertEquals(BackgroundWakes(), store.wakes.first())

        store.woken(Instant.fromEpochSeconds(1))
        store.asked(Instant.fromEpochSeconds(2), WakeAnswer.Unavailable)
        store.asked(Instant.fromEpochSeconds(3), WakeAnswer.Accepted)
        val latest = BackgroundWakes(Instant.fromEpochSeconds(3), WakeAnswer.Accepted, Instant.fromEpochSeconds(1))
        assertEquals(latest, store.wakes.first())

        disk.broken = true
        store.woken(Instant.fromEpochSeconds(4)) // a full disk mustn't stop the sync that comes next
        disk.broken = false
        assertEquals(latest, store.wakes.first())
    }

    @Test
    fun settingsThatCannotBeReadLookEmptyUntilTheyCan() = runTest {
        val disk = MemoryDataStore()
        val store = DataStorePairedRingStore(disk)
        store.save(ring, keyNeedsBackup = true)
        disk.broken = true

        val seen = mutableListOf<RingSettings>()
        backgroundScope.launch { store.settings.collect { seen += it } }
        runCurrent()
        assertEquals(listOf(RingSettings(demoOverride = false)), seen)

        disk.broken = false
        advanceTimeBy(6.seconds)
        assertEquals(RingSettings(ring, keyNeedsBackup = true), seen.last(), "read again by itself")
        // Ring and switch arrive together, so no moment looks like "no ring, switch untouched".
        assertTrue(seen.none { it.usesDemoData(byDefault = true) }, "never made-up nights instead of real ones")
    }

    @Test
    fun theSwitchDecidesAndOtherwiseDemoDataEndsWithThePairing() {
        assertTrue(RingSettings().usesDemoData(byDefault = true))
        assertFalse(RingSettings().usesDemoData(byDefault = false))
        assertFalse(RingSettings(ring).usesDemoData(byDefault = true))
        assertTrue(RingSettings(ring, demoOverride = true).usesDemoData(byDefault = false))
        assertFalse(RingSettings(demoOverride = false).usesDemoData(byDefault = true))
    }

    /** "Not paired" and "couldn't tell" must stay different where something acts on the answer. */
    @Test
    fun oneOffReadsAndWritesReportADiskProblem() = runTest {
        val store = DataStorePairedRingStore(MemoryDataStore().apply { broken = true })

        assertFailsWith<RingError.Internal> { store.read().ring }
        assertFailsWith<RingError.Internal> { store.save(ring, keyNeedsBackup = true) }
        assertFailsWith<RingError.Internal> { store.confirmKeyBackup() }
        val problem = assertFailsWith<RingError.Internal> { store.setDemoOverride(true) }
        assertFalse(DISK_PATH in problem.toString(), "the original message can contain the path")
    }

    @Test
    fun remindersStayOffUntilTheyAreSwitchedOn() = runTest {
        val disk = MemoryDataStore()
        val store = DataStoreReminderStore(disk)
        assertFalse(store.isOn.first())

        store.setOn(true)
        assertTrue(store.isOn.first())

        disk.broken = true
        assertFalse(store.isOn.first(), "unreadable looks off")
        assertFailsWith<RingError.Internal> { store.setOn(false) }
    }

    /** DataStore semantics without the file: enough to test the stores' own mapping. */
    private class MemoryDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        var broken = false
        override val data: Flow<Preferences> = flow {
            if (broken) error(DISK_PATH)
            emitAll(state)
        }

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            if (broken) error(DISK_PATH)
            return transform(state.value).also { state.value = it }
        }
    }

    private companion object {
        const val DISK_PATH = "/data/user/0/settings"
    }
}
