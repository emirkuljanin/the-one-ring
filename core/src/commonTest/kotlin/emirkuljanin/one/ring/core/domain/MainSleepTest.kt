package emirkuljanin.one.ring.core.domain

import emirkuljanin.one.ring.core.demo.SyntheticSummary
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.selectMainSleeps
import emirkuljanin.one.ring.core.testing.FIXTURE_TODAY
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MainSleepTest {
    private fun night(date: String, inBed: Double?) = Night(
        wakeDate = LocalDate.parse(date), startUnixS = null, endUnixS = null, inBedHours = inBed,
        asleepMin = null, efficiencyPct = null, restingHrBpm = null, hrvRmssdMs = null, spo2Percent = null,
    )

    @Test
    fun picksTheLongestSleepOfAtLeastThreeHoursPerWakeDate() {
        val main = selectMainSleeps(
            listOf(
                night("2026-12-17", 7.2),
                night("2026-12-18", 0.6), // nap
                night("2026-12-18", 4.0),
                night("2026-12-18", 6.5),
                night("2026-12-16", 2.9), // too short: no main sleep that day
            ),
        )
        assertEquals(listOf(LocalDate(2026, 12, 17), LocalDate(2026, 12, 18)), main.map { it.wakeDate })
        assertEquals(6.5, main.last().inBedHours)
    }

    @Test
    fun syntheticSummaryIsDeterministic() {
        val a = SyntheticSummary.json(FIXTURE_TODAY, TimeZone.UTC, nights = 20, seed = 7)
        val b = SyntheticSummary.json(FIXTURE_TODAY, TimeZone.UTC, nights = 20, seed = 7)
        val c = SyntheticSummary.json(FIXTURE_TODAY, TimeZone.UTC, nights = 20, seed = 8)
        assertEquals(a, b)
        assertTrue(a != c)
    }
}
