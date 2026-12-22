package emirkuljanin.one.ring.core.domain.scoring

import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.trends.NightMetric

/**
 * How good the sleep of the newest night was: enough of it, unbroken, and with deep and REM sleep
 * (docs/scores.md → Rest).
 *
 * @param mainSleeps oldest first. The last one is scored, and the ones before it say what's usual.
 * @param sleepNeedHours the target for the time asleep. Without one it's 8 hours.
 */
fun rest(mainSleeps: List<Night>, sleepNeedHours: Double?): ScoreResult {
    val newest = mainSleeps.lastOrNull() ?: return combine(emptyList())
    fun higherIsBetter(input: ScoreInput, metric: NightMetric) =
        compared(input, WEIGHT, mainSleeps, metric, SubScore.HigherIsBetter)
    return combine(
        listOf(
            asleep(ASLEEP_WEIGHT, newest, sleepNeedHours),
            higherIsBetter(ScoreInput.Efficiency, NightMetric.Efficiency),
            higherIsBetter(ScoreInput.DeepSleep, NightMetric.DeepSleep),
            higherIsBetter(ScoreInput.RemSleep, NightMetric.RemSleep),
        ),
    )
}

private const val ASLEEP_WEIGHT = 40

/** Of each of the others. */
private const val WEIGHT = 20
