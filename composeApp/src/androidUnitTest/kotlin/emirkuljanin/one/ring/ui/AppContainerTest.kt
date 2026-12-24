package emirkuljanin.one.ring.ui

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.demo.awaitKnown
import emirkuljanin.one.ring.core.domain.model.CaloriesFor
import emirkuljanin.one.ring.core.domain.model.Person
import emirkuljanin.one.ring.core.domain.model.Sex
import emirkuljanin.one.ring.core.domain.reminders.Reminder
import emirkuljanin.one.ring.core.platform.AppPaths
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.SyncRecord
import emirkuljanin.one.ring.core.settings.SyncRunResult
import emirkuljanin.one.ring.core.settings.SyncTrigger
import emirkuljanin.one.ring.core.settings.UserDetails
import emirkuljanin.one.ring.core.testing.FakePhoneNotifications
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.core.testing.syntheticSummaryJson
import emirkuljanin.one.ring.ui.testing.UiTestSupport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.time.Duration.Companion.days
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** What a restart of a debug build (demo mode by default) keeps from the settings file. */
@OptIn(ExperimentalTime::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [UiTestSupport.SCREENSHOT_SDK])
class AppContainerTest {
    private val ring = PairedRing("FAKE00001234", "00:11:22:33:44:55", Instant.fromEpochSeconds(1_799_000_000))

    /** Runs [write] in one "process" and returns the container of the next, over the same files. */
    private suspend fun restartAfter(write: suspend (AppContainer) -> Unit): AppContainer {
        val paths: AppPaths = UiTestSupport.tempPaths()
        val first = UiTestSupport.demoContainer(paths)
        write(first)
        first.stop()
        return UiTestSupport.demoContainer(paths)
    }

    /** DataStore allows one instance per file, so the old one has to be gone first. */
    private suspend fun AppContainer.stop() = checkNotNull(appScope.coroutineContext[Job]).cancelAndJoin()

    @Test
    fun aFreshDebugInstallStartsWithDemoData() = runBlocking {
        val container = UiTestSupport.demoContainer()

        assertTrue(container.demoMode.awaitKnown())
        container.stop()
    }

    @Test
    fun withDemoDataSwitchedOffNoMadeUpNightEverShows() = runBlocking {
        val container = restartAfter { it.settings.pairedRing.setDemoOverride(false) }
        val shown = mutableListOf<SummaryState>()
        val watching = launch(Dispatchers.Unconfined) { container.summaryRepository.state.collect { shown += it } }

        // Like TodayViewModel: right away, before the settings can have been read.
        val refresh = async { container.summaryRepository.refresh() }
        refresh.await()

        // The container reloads once itself, so wait for the state to settle.
        val settled = container.summaryRepository.state.first { it != SummaryState.Loading }
        assertEquals(SummaryState.NoData(NoDataReason.NotPaired), settled)
        assertTrue(shown.none { it is SummaryState.Ready })
        watching.cancelAndJoin()
        container.stop()
    }

    @Test
    fun aPairedRingTurnsDemoOffAndKeepsTheBackupReminder() = runBlocking {
        val container = restartAfter { it.settings.pairedRing.save(ring, keyNeedsBackup = true) }

        assertFalse(container.demoMode.awaitKnown())
        assertTrue(container.settings.pairedRing.read().keyNeedsBackup)
        container.stop()
    }

    /** The screens only watch: nobody else asks for the first load. */
    @Test
    fun aStartLoadsTheSummaryOnce() = runBlocking {
        val paths = UiTestSupport.tempPaths()
        val first = UiTestSupport.demoContainer(paths)
        first.settings.pairedRing.save(ring, keyNeedsBackup = false)
        first.stop()
        File(paths.dbPath).writeText("exists")
        var loads = 0
        val fake = FakeRingCore(summary = syntheticSummaryJson(nights = 3))
        val counting = object : RingCore by fake {
            override suspend fun summaryJson(dbPath: String, tzOffsetHours: Double, person: Person?): String {
                loads++
                return fake.summaryJson(dbPath, tzOffsetHours, person)
            }
        }

        val container = UiTestSupport.demoContainer(paths, counting)
        container.summaryRepository.state.first { it is SummaryState.Ready }
        delay(300) // long enough for a second load to start

        assertEquals(1, loads)
        container.stop()
    }

    /** The app was killed while the user picked a place for an export. */
    @Test
    fun aLeftoverExportCopyIsDeletedAtTheStart() = runBlocking {
        val paths = UiTestSupport.tempPaths()
        val copy = File(paths.cacheDir, "export/one-ring-2026-12-01.db")
        copy.parentFile!!.mkdirs()
        copy.writeText("synthetic")

        val container = UiTestSupport.demoContainer(paths)

        withTimeout(10_000) { while (copy.exists()) delay(20) }
        container.stop()
    }

    /** From the settings files to the phone, with the words in the phone's language. */
    @Test
    fun aPairedRingWithRemindersOnGetsOne() = runBlocking {
        val notifications = FakePhoneNotifications()
        val container = UiTestSupport.demoContainer(phoneNotifications = notifications)
        val now = container.clock.now()

        container.settings.pairedRing.save(ring, keyNeedsBackup = false)
        container.settings.syncStatus.record(
            SyncRecord(now, SyncTrigger.Manual, SyncRunResult(SyncRunResult.Kind.Synced), ringSynced = true),
        )
        container.settings.reminders.setOn(true)

        withTimeout(10_000) { while (Reminder.SyncRing !in notifications.planned) delay(20) }
        val (at, text) = notifications.planned.getValue(Reminder.SyncRing)
        assertEquals(now + 2.days, at)
        assertEquals("Time to sync your ring", text.title)
        container.stop()
    }

    /** From the form to the calories: the summary loads again by itself. */
    @Test
    fun savingDetailsMakesTheCaloriesTheUsers() = runBlocking {
        val container = UiTestSupport.demoContainer()
        container.summaryRepository.state.first { it is SummaryState.Ready }

        container.settings.userDetails.save(UserDetails(Sex.Female, birthYear = 1985, weightKg = 62.5))

        withTimeout(10_000) {
            container.summaryRepository.state.first {
                it is SummaryState.Ready &&
                    it.summary.caloriesFor == CaloriesFor.User
            }
        }
        container.stop()
    }
}
