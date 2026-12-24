package emirkuljanin.one.ring.core.domain.reminders

import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class ReminderTest {
    private val oslo = TimeZone.of("Europe/Oslo")

    private fun at(local: String): Instant = LocalDateTime.parse(local).toInstant(oslo)

    private fun Instant.local(): String = toLocalDateTime(oslo).toString()

    private fun syncReminder(lastSync: String) = syncReminderAt(at(lastSync), oslo).local()

    private fun renewReminder(expires: String) = renewReminderAt(at(expires), oslo).local()

    @Test
    fun aSyncReminderComesTwoDaysAfterTheLastSync() {
        assertEquals("2026-12-19T14:30", syncReminder("2026-12-17T14:30"))
    }

    @Test
    fun atNightItWaitsForTheMorning() {
        assertEquals("2026-12-19T09:00", syncReminder("2026-12-17T03:00"))
        assertEquals("2026-12-19T09:00", syncReminder("2026-12-17T08:59"))
        assertEquals("2026-12-19T09:00", syncReminder("2026-12-17T09:00"))
        assertEquals("2026-12-19T20:59", syncReminder("2026-12-17T20:59"))
        assertEquals("2026-12-20T09:00", syncReminder("2026-12-17T21:00"))
        assertEquals("2027-01-01T09:00", syncReminder("2026-12-29T23:30"))
    }

    @Test
    fun aRenewalReminderComesTwoDaysBeforeTheAppStopsOpening() {
        assertEquals("2026-12-29T14:05", renewReminder("2026-12-31T14:05"))
        assertEquals("2026-12-29T09:00", renewReminder("2026-12-31T02:00"))
        assertEquals("2026-12-30T09:00", renewReminder("2026-12-31T22:00"))
    }

    /** Whatever the hour, there's time left: the ring stores about 72 hours, and renewing needs a computer. */
    @Test
    fun theMorningIsNeverTooLate() {
        val start = at("2026-12-17T00:00")
        repeat(24 * 4) { quarter ->
            val time = start + 15.minutes * quarter
            assertTrue(syncReminderAt(time, oslo) - time in 48.hours..60.hours)
            assertTrue(time - renewReminderAt(time, oslo) in 36.hours..48.hours)
        }
    }

    /** The clocks go forward on 28 March 2027: two days are still 48 hours, and the morning is still at nine. */
    @Test
    fun summerTimeKeepsTheMorningAtNine() {
        assertEquals("2027-03-28T15:00", syncReminder("2027-03-26T14:00"))
        assertEquals("2027-03-28T09:00", syncReminder("2027-03-26T01:00"))
    }
}
