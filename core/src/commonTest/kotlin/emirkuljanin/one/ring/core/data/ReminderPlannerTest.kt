package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.domain.reminders.Reminder
import emirkuljanin.one.ring.core.platform.ReminderText
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.testing.FakePairedRingStore
import emirkuljanin.one.ring.core.testing.FakePhoneNotifications
import emirkuljanin.one.ring.core.testing.FakeReminderStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class, ExperimentalCoroutinesApi::class)
class ReminderPlannerTest {
    private var now = Instant.parse("2026-12-17T12:00:00Z")
    private val clock = object : Clock {
        override fun now(): Instant = now
    }
    private val ring = PairedRing("FAKE00001234", "00:11:22:33:44:55", Instant.fromEpochSeconds(1_799_000_000))
    private val rings = FakePairedRingStore(ring)
    private val store = FakeReminderStore(on = true)
    private val demoMode = MutableStateFlow<Boolean?>(false)
    private val lastRingSyncAt = MutableStateFlow<Instant?>(now)
    private val notifications = FakePhoneNotifications()
    private var expiresAt: Instant? = null

    private fun planner() = ReminderPlanner(
        notifications,
        store.isOn,
        demoMode,
        rings.settings,
        lastRingSyncAt,
        appExpiresAt = { expiresAt },
        textOf = { ReminderText(it.name, "synthetic") },
        clock,
        TimeZone.UTC,
    )

    /** Like a start of the app. */
    private fun TestScope.start() = planner().also {
        backgroundScope.launch { it.keepPlanned() }
        runCurrent()
    }

    private fun plannedAt(reminder: Reminder = Reminder.SyncRing) = notifications.planned[reminder]?.first

    @Test
    fun everySyncThatWorksMovesTheReminder() = runTest {
        start()
        assertEquals(now + 2.days, plannedAt())
        assertEquals("SyncRing", notifications.planned[Reminder.SyncRing]?.second?.title)

        now += 5.hours
        lastRingSyncAt.value = now
        runCurrent()

        assertEquals(now + 2.days, plannedAt())
    }

    @Test
    fun nothingIsPlannedWithoutAReasonTo() = runTest {
        start()
        val planned = plannedAt()

        store.isOn.value = false
        runCurrent()
        assertEquals(null, plannedAt(), "switched off")
        store.isOn.value = true
        runCurrent()
        assertEquals(planned, plannedAt())

        demoMode.value = true
        runCurrent()
        assertEquals(null, plannedAt(), "demo data")
        demoMode.value = false
        runCurrent()
        assertEquals(planned, plannedAt())

        lastRingSyncAt.value = null
        runCurrent()
        assertEquals(null, plannedAt(), "never synced")
    }

    @Test
    fun withoutARingNothingIsPlanned() = runTest {
        rings.settings.value = rings.settings.value.copy(ring = null)
        start()
        assertEquals(null, plannedAt())
    }

    /** The phone may have refused the plan while notifications were blocked. */
    @Test
    fun comingBackToTheAppPlansAgain() = runTest {
        val planner = start()
        val planned = plannedAt()
        notifications.planned.clear()

        planner.planAgain()
        runCurrent()

        assertEquals(planned, plannedAt())
    }

    /** Without [ReminderPlanner.keepPlanned]: on iOS the app is paused before that gets its turn. */
    @Test
    fun aBackgroundSyncMovesTheReminderRightAway() = runTest {
        val planner = planner()
        now += 1.days
        lastRingSyncAt.value = now

        planner.planNow()

        assertEquals(now + 2.days, plannedAt())
    }

    /** Cancelling would take away the notification, or stop one that Android delivers late. */
    @Test
    fun aReminderWhoseTimeHasComeIsLeftAlone() = runTest {
        now += 2.days
        start()

        assertTrue(notifications.planned.isEmpty(), "it isn't shown a second time")
        assertFalse(Reminder.SyncRing in notifications.cancelled)
    }

    @Test
    fun nothingHappensUntilTheSettingsAreKnown() = runTest {
        demoMode.value = null
        start()
        assertTrue(notifications.planned.isEmpty())
        assertTrue(notifications.cancelled.isEmpty())
    }

    /** The app stops opening whatever the ring or the demo switch says. */
    @Test
    fun anInstallThatExpiresIsAnnounced() = runTest {
        expiresAt = now + 7.days
        demoMode.value = true
        rings.settings.value = rings.settings.value.copy(ring = null)
        start()
        assertEquals(now + 5.days, plannedAt(Reminder.RenewApp))

        store.isOn.value = false
        runCurrent()
        assertEquals(null, plannedAt(Reminder.RenewApp))
    }

    @Test
    fun aSyncInTheMeantimeMakesALateReminderWrong() = runTest {
        val planner = start()
        now += 2.days
        assertTrue(planner.isDueNow(Reminder.SyncRing))
        assertFalse(planner.isDueNow(Reminder.RenewApp), "this install doesn't expire")

        lastRingSyncAt.value = now
        assertFalse(planner.isDueNow(Reminder.SyncRing))
    }

    /** The phone's clock was set back after the job was planned. */
    @Test
    fun aJobThatStartsTooEarlyIsPlannedAgain() = runTest {
        val planner = start()
        val at = now + 2.days
        now = at - 1.seconds
        notifications.planned.clear()

        assertFalse(planner.isDueNow(Reminder.SyncRing))
        assertEquals(at, plannedAt())

        now = at
        assertTrue(planner.isDueNow(Reminder.SyncRing))
    }

    /** Android can hold a job back for hours, for example until the phone is charging. */
    @Test
    fun aJobThatStartsAtNightWaitsForTheMorning() = runTest {
        val planner = start()
        val morning = Instant.parse("2026-12-20T09:00:00Z")
        listOf("2026-12-19T21:00:00Z", "2026-12-19T23:30:00Z", "2026-12-20T02:00:00Z").forEach { night ->
            now = Instant.parse(night)
            notifications.planned.clear()

            assertFalse(planner.isDueNow(Reminder.SyncRing), night)
            assertEquals(morning, plannedAt(), night)
        }

        now = morning
        assertTrue(planner.isDueNow(Reminder.SyncRing))
    }
}
