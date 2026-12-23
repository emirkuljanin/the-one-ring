package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.ui.text.english
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class TimeLabelsTest {
    private val now = Instant.parse("2026-12-19T09:00:00Z")

    @Test
    fun lastSyncShowsLocalTimeAndAge() {
        assertEquals("06:00 · 3 h ago", lastSyncLabel(now - 3.hours, now, TimeZone.UTC).english())
        assertEquals("08:55 · 5 min ago", lastSyncLabel(now - 5.minutes, now, TimeZone.UTC).english())
        assertEquals("08:59 · just now", lastSyncLabel(now - 30.seconds, now, TimeZone.UTC).english())
        assertEquals("09:00 · 3 days ago", lastSyncLabel(now - 3.days, now, TimeZone.UTC).english())
    }
}
