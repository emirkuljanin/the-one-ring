package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.data.dto.SummaryDto
import emirkuljanin.one.ring.core.demo.SyntheticSummary
import emirkuljanin.one.ring.core.domain.model.ActivityDay
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.testing.FIXTURE_TODAY
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ActivityDataTest {
    private fun summary(json: String): Summary = JsonFormat.decodeFromString<SummaryDto>(json).toDomain()

    @Test
    fun readsDaysInOrderAndAveragesTheQuartersOfAnHour() {
        val quarters = List(96) { if (it in 32..35) it - 31 else 0 } // 08:00 to 09:00: 1, 2, 3, 4
        val days = summary(
            """{"activity_daily":{
                "2026-12-18":{"steps":8200.0,"active_kcal":410.0,"total_kcal":2160.0,"distance_m":6248.4},
                "2026-12-17":{"steps":null},"someday":{"steps":1.0}},
                "activity_profile":{"2026-12-18":$quarters,"2026-12-17":[1.0]}}""",
        ).activityDays

        assertEquals(
            listOf(
                ActivityDay(LocalDate(2026, 12, 17), null, null, null, null),
                ActivityDay(
                    LocalDate(2026, 12, 18),
                    steps = 8200,
                    activeKcal = 410,
                    totalKcal = 2160,
                    distanceM = 6248.4,
                    intensityByHour = List(24) { if (it == 8) 2.5 else 0.0 },
                ),
            ),
            days,
        )
    }

    @Test
    fun aSummaryWithoutActivityHasNoDays() {
        assertEquals(emptyList(), summary("""{"nights":[]}""").activityDays)
    }

    @Test
    fun demoDaysEndNow() {
        fun days(now: LocalTime) = summary(SyntheticSummary.json(FIXTURE_TODAY, TimeZone.UTC, now = now)).activityDays

        val morning = days(LocalTime(9, 0))
        assertEquals(58, morning.size, "60 days without the two missing ones")
        assertEquals(FIXTURE_TODAY, morning.last().date)
        assertTrue(morning.last().intensityByHour.drop(9).all { it == 0.0 }, "nothing after 09:00")
        assertTrue(morning.dropLast(1).all { assertNotNull(it.steps) in 1_000..20_000 })

        assertEquals(morning.dropLast(1), days(LocalTime(22, 0)).dropLast(1), "earlier days don't change")
        assertTrue(days(LocalTime(22, 0)).last().steps!! > morning.last().steps!!)
    }
}
