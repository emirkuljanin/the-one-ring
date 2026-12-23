package emirkuljanin.one.ring.core.domain.scoring

import emirkuljanin.one.ring.core.domain.model.ActivityDay
import emirkuljanin.one.ring.core.domain.trends.DayMetric
import emirkuljanin.one.ring.core.domain.trends.dayAgainstEarlier
import kotlinx.datetime.LocalDate

/**
 * How active the user was on [date], against their own usual (docs/scores.md → Motion). Only a day that is over has a
 * score, because half a day would always look lazy next to whole ones.
 *
 * @param days oldest first. The ones before [date] say what's usual.
 */
fun motion(days: List<ActivityDay>, date: LocalDate): ScoreResult {
    // Any minute on the finger burns something, so a day with nothing at all wasn't worn.
    val worn = days.filter { it.activeKcal != 0 }
    fun moreIsBetter(input: ScoreInput, weight: Int, metric: DayMetric) =
        compared(input, weight, dayAgainstEarlier(worn, metric, date), SubScore.HigherIsBetter)
    val parts = listOf(
        moreIsBetter(ScoreInput.ActiveCalories, CALORIES_WEIGHT, DayMetric.ActiveCalories),
        moreIsBetter(ScoreInput.Steps, STEPS_WEIGHT, DayMetric.Steps),
        moreIsBetter(ScoreInput.ActiveHours, HOURS_WEIGHT, DayMetric.ActiveHours),
    )
    val result = combine(parts)
    // Too few days comes first: then there is no score when the day is over either.
    return if (isOver(days, date) || result.noScore is NoScore.TooFewEarlier) {
        result
    } else {
        withoutScore(parts, NoScore.DayNotOver)
    }
}

/** The newest day that can have a score. */
fun lastFullDay(days: List<ActivityDay>): LocalDate? = days.lastOrNull { isOver(days, it.date) }?.date

/** Data from a later day is the only proof that all of [date] was synced: the clock can't tell. */
private fun isOver(days: List<ActivityDay>, date: LocalDate): Boolean = days.any { it.date > date }

private const val CALORIES_WEIGHT = 40
private const val STEPS_WEIGHT = 30
private const val HOURS_WEIGHT = 30
