package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.core.domain.model.ActivityDay
import emirkuljanin.one.ring.core.testing.FIXTURE_TODAY
import emirkuljanin.one.ring.ui.text.asUiText
import emirkuljanin.one.ring.ui.text.english
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.minus
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the Motion card says. The numbers themselves are tested in `MotionTest`. */
class MotionCardTest {
    private fun day(daysAgo: Int, kcal: Int = 400, steps: Int = 8_000, activeHours: Int = 5) = ActivityDay(
        date = FIXTURE_TODAY.minus(DatePeriod(days = daysAgo)),
        steps = steps,
        activeKcal = kcal,
        totalKcal = null,
        distanceM = null,
        intensityByHour = List(24) { if (it < activeHours) 1.0 else 0.1 },
    )

    private fun history(days: Int) = (days + 1 downTo 2).map { day(it) }

    private fun card(yesterday: ActivityDay, earlier: Int = 14) =
        motionCard(history(earlier) + yesterday + day(0), yesterday.date, date = "Yesterday".asUiText())

    @Test
    fun whatMovedItHasItsUnits() {
        val card = card(day(1, kcal = 455, steps = 6_900, activeHours = 4))
        assertEquals("Motion" to "Yesterday", card.title.english() to card.date?.english())
        assertEquals(
            "How active you were, out of 100. With everything at your usual it's 75",
            card.explanation.english(),
        )
        assertEquals("73", card.score.english())
        assertEquals(
            listOf(
                Triple("Active calories", "455 kcal, +55 kcal vs usual", "+10"),
                Triple("Steps", "6,900 steps, −1,100 steps vs usual", "−8"),
                Triple("Active hours", "4 h, −1 h vs usual", "−4"),
            ),
            card.movers.map { it.english() },
        )
    }

    @Test
    fun itSpeaksOfDays() {
        assertEquals("Not enough days yet (3/5)", card(day(1), earlier = 3).explanation.english())
        assertEquals(
            listOf("Low confidence: there were few days or measurements to go by"),
            card(day(1), 5).notes.drop(1).map { it.english() },
        )

        val days = history(8) + day(1) + day(0)
        val olderDay = motionCard(days, day(6).date, date = null)
        assertEquals("Not enough days before it (3/5)", olderDay.explanation.english())
        assertEquals(
            "Too little was measured that day",
            motionCard(days, day(20).date, date = null).explanation.english(),
        )
    }

    @Test
    fun aDayThatMayBeIncompleteSaysWhatItNeeds() {
        val needsMore = "Needs data from a later day, to be sure this one is complete"
        assertEquals(needsMore, motionCard(history(8) + day(0), FIXTURE_TODAY, date = null).explanation.english())
        // Not worn since: the ring did sync, and still nothing shows that the 17th is complete.
        assertEquals(needsMore, motionCard(history(8) + day(1), day(1).date, date = null).explanation.english())
        // Nor is a score promised while there are too few days.
        assertEquals(
            "Not enough days yet (2/5)",
            motionCard(history(2) + day(0), FIXTURE_TODAY, null).explanation.english(),
        )
        assertEquals("Not enough days yet (0/5)", motionCard(listOf(day(0)), FIXTURE_TODAY, null).explanation.english())
    }
}
