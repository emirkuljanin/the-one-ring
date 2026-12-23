package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.data.dto.SummaryDto
import emirkuljanin.one.ring.core.domain.model.Battery
import emirkuljanin.one.ring.core.domain.model.RingInfo
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.model.TimedValue
import emirkuljanin.one.ring.core.domain.model.stretches
import emirkuljanin.one.ring.core.testing.syntheticSummaryJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class BatteryDataTest {
    private fun summary(json: String): Summary = JsonFormat.decodeFromString<SummaryDto>(json).toDomain()

    private fun device(fields: String) = summary("""{"generated_at":1797580800.0,"nights":[],"device":{$fields}}""")

    @Test
    fun theNewestHistoryPointDatesTheReading() {
        val battery = device(
            """"battery_pct":63,"battery_fresh_hours":2.4,
                "battery_history":[[1797571200.0,64.0],[1797570000.0,65.0],[1797572000.4,63.0],[1797572100.0,null]]""",
        ).battery

        val history = listOf(
            TimedValue(1_797_570_000, 65.0),
            TimedValue(1_797_571_200, 64.0),
            TimedValue(1_797_572_000, 63.0),
        )
        assertEquals(Battery(63, Instant.fromEpochSeconds(1_797_572_000), history), battery)
    }

    @Test
    fun withoutAHistoryTheAgeDatesTheReading() {
        val battery =
            assertNotNull(device(""""battery_pct":63,"battery_fresh_hours":2.5,"battery_history":[]""").battery)

        assertEquals(Instant.fromEpochSeconds(1_797_580_800) - 2.hours - 30.minutes, battery.recordedAt)
        assertEquals(emptyList(), battery.history)
    }

    @Test
    fun aReadingWithoutATimeStaysUndated() {
        val battery = assertNotNull(device(""""battery_pct":63,"battery_fresh_hours":null""").battery)

        assertEquals(63, battery.percent)
        assertNull(battery.recordedAt)
    }

    @Test
    fun aLevelThatCannotBeTrueIsNotShown() {
        assertNull(device(""""battery_pct":255,"battery_fresh_hours":1.0""").battery)
        assertEquals(
            64,
            device(""""battery_pct":255,"battery_history":[[1797571200.0,64.0]]""").battery?.percent,
            "the newest believable reading counts",
        )
        assertNull(device(""""serial":"FAKE00001234"""").battery)
        assertNull(summary("""{"nights":[]}""").battery)
    }

    @Test
    fun theRingsSerialIsShortenedAtOnce() {
        val fields = """"serial":"FAKE00001234","mac":"00:11:22:33:44:55","firmware":"2.9.1","total_events":48200"""
        val summary = device(fields)

        assertEquals(RingInfo("…1234", "2.9.1", 48_200), summary.ring)
        assertFalse("FAKE" in summary.toString() || "00:11" in summary.toString())
    }

    @Test
    fun aRingThatIsNotKnownYetIsNull() {
        assertNull(device(""""serial":null""").ring)
        assertNull(summary("""{"nights":[]}""").ring)
    }

    @Test
    fun theDemoBatteryLooksLikeARealOne() {
        val battery = assertNotNull(summary(syntheticSummaryJson()).battery)

        assertEquals(battery.percent.toDouble(), battery.history.last().value)
        assertEquals(battery.recordedAt?.epochSeconds, battery.history.last().unixS)
        assertEquals(14 * 86_400L, battery.history.last().unixS - battery.history.first().unixS)
        assertTrue(battery.history.all { it.value in 0.0..100.0 })
        assertTrue(battery.history.any { it.value == 100.0 }, "it was charged")
        assertEquals(2, battery.history.stretches(maxGapS = 7_200).size)
    }
}
