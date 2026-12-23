package emirkuljanin.one.ring.core.domain

import emirkuljanin.one.ring.core.domain.model.ActivityDay
import emirkuljanin.one.ring.core.domain.scoring.NoScore
import emirkuljanin.one.ring.core.domain.scoring.ScoreInput
import emirkuljanin.one.ring.core.domain.scoring.ScoreResult
import emirkuljanin.one.ring.core.domain.scoring.lastFullDay
import emirkuljanin.one.ring.core.domain.scoring.motion
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The formula of docs/scores.md → Motion, on made-up days. What it shares with Recharge is in `RechargeTest`. */
class MotionTest {
    private val today = LocalDate(2026, 12, 18)
    private val yesterday = daysAgo(1)

    private fun daysAgo(days: Int) = today.minus(DatePeriod(days = days))

    /** Unless changed, one standard deviation is 25 kcal, 500 steps and 1 active hour: every usual day is the same. */
    private fun day(date: LocalDate, kcal: Int? = 400, steps: Int? = 8_000, activeHours: Int? = 5) = ActivityDay(
        date = date,
        steps = steps,
        activeKcal = kcal,
        totalKcal = null,
        distanceM = null,
        intensityByHour = activeHours?.let { active -> List(24) { if (it < active) 0.5 else 0.49 } }.orEmpty(),
    )

    private fun history(days: Int) = (days + 1 downTo 2).map { day(daysAgo(it)) }

    /** Scores yesterday. Today has data, so yesterday is over. */
    private fun score(day: ActivityDay, earlier: List<ActivityDay> = history(14)) =
        motion(earlier + day + day(today, kcal = 10, steps = 0, activeHours = 0), yesterday)

    private fun ScoreResult.points(input: ScoreInput) = contributors.single { it.input == input }.points

    private fun assertPoints(expected: Double, actual: Double?) = assertEquals(expected, assertNotNull(actual), 0.001)

    @Test
    fun aUsualDay() {
        val score = score(day(yesterday))
        assertEquals(75, score.value)
        assertEquals(75, score.usual)
        assertEquals(1.0, score.confidence)
        score.contributors.forEach { assertPoints(0.0, it.points) }
    }

    @Test
    fun whatMovedIt() {
        // One standard deviation more, two more, and three fewer.
        val score = score(day(yesterday, kcal = 425, steps = 9_000, activeHours = 2))
        assertPoints(0.40 * 12.5, score.points(ScoreInput.ActiveCalories))
        assertPoints(0.30 * 25, score.points(ScoreInput.Steps))
        assertPoints(-0.30 * 37.5, score.points(ScoreInput.ActiveHours))
        assertEquals(76, score.value)
    }

    @Test
    fun extremeDaysStayWithinTheScale() {
        assertEquals(100, score(day(yesterday, kcal = 3_000, steps = 60_000, activeHours = 24)).value)
        // Eight below the usual. From five, the hours alone would still leave a few points.
        val busyDays = history(14).map { day(it.date, activeHours = 8) }
        assertEquals(0, score(day(yesterday, kcal = 1, steps = 0, activeHours = 0), busyDays).value)
    }

    @Test
    fun moreMovementNeverScoresLower() {
        fun assertNeverFalls(scores: List<ScoreResult>) {
            val values = scores.map { assertNotNull(it.value) }
            assertEquals(values.sorted(), values)
            assertTrue(values.first() < values.last())
        }
        assertNeverFalls((10..900 step 10).map { score(day(yesterday, kcal = it)) })
        assertNeverFalls((0..20_000 step 100).map { score(day(yesterday, steps = it)) })
        assertNeverFalls((0..24).map { score(day(yesterday, activeHours = it)) })
    }

    @Test
    fun onlyADayThatIsOverHasAScore() {
        val days = history(14) + day(yesterday)
        assertEquals(NoScore.DayNotOver, motion(days, yesterday).noScore)
        assertEquals(daysAgo(2), lastFullDay(days))

        val withToday = days + day(today)
        assertEquals(75, motion(withToday, yesterday).value)
        assertEquals(NoScore.DayNotOver, motion(withToday, today).noScore)
        assertEquals(yesterday, lastFullDay(withToday))

        assertNull(lastFullDay(listOf(day(today))))
        assertNull(lastFullDay(emptyList()))
        assertEquals(NoScore.DayNotOver, motion(emptyList(), today).noScore)
    }

    @Test
    fun todayDoesNotPromiseAScoreWithTooFewDays() {
        assertEquals(NoScore.TooFewEarlier(4), motion(history(4) + day(today), today).noScore)
        assertEquals(NoScore.DayNotOver, motion(history(5) + day(today), today).noScore)
    }

    @Test
    fun laterDaysDoNotCountAsUsual() {
        val days = history(14) + day(yesterday) + day(today, kcal = 4_000, steps = 40_000, activeHours = 20)
        assertEquals(motion(days, yesterday), motion(days.dropLast(1) + day(today), yesterday))
    }

    @Test
    fun aDayTheRingWasNotWornIsNotALazyOne() {
        val notWorn = day(yesterday, kcal = 0, steps = 0, activeHours = 0)
        assertEquals(NoScore.TooLittleMeasured, score(notWorn).noScore)

        // Nor does it count as an earlier day: these leave four.
        val earlier = history(8).mapIndexed { i, day ->
            if (i < 4) day.copy(activeKcal = 0, steps = 0, intensityByHour = List(24) { 0.0 }) else day
        }
        assertEquals(NoScore.TooFewEarlier(4), score(day(yesterday), earlier).noScore)
    }

    @Test
    fun fewDaysAndMissingInputs() {
        assertEquals(NoScore.TooFewEarlier(4), score(day(yesterday), history(4)).noScore)
        assertEquals(75, score(day(yesterday), history(5)).value)
        assertEquals(NoScore.TooLittleMeasured, motion(history(14) + day(today), yesterday).noScore)

        val withoutHours = score(day(yesterday, activeHours = null))
        assertEquals(75, withoutHours.value)
        assertEquals(0.7, withoutHours.confidence, 0.001)
        assertNull(withoutHours.points(ScoreInput.ActiveHours))
    }

    @Test
    fun anActiveHourAveragesHalfAMet() {
        assertEquals(5, day(today).activeHours)
        assertNull(day(today, activeHours = null).activeHours)

        // Adds up to 2.00, but its average comes out just below 0.5.
        val hour = listOf(0.7, 0.6, 0.4, 0.3).average()
        assertTrue(hour < 0.5)
        assertEquals(1, day(today).copy(intensityByHour = listOf(hour, 0.4975)).activeHours)
    }
}
