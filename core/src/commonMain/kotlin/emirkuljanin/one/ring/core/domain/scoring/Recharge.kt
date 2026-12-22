package emirkuljanin.one.ring.core.domain.scoring

import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.trends.NightMetric

/** How recovered the user is after the newest night, against their own usual (docs/scores.md → Recharge). */
fun Summary.recharge(): ScoreResult = recharge(mainSleeps, sleepNeedHours)

/**
 * @param mainSleeps oldest first. The last one is scored, and the ones before it say what's usual.
 * @param sleepNeedHours the target for the time asleep. Without one it's 8 hours.
 */
fun recharge(mainSleeps: List<Night>, sleepNeedHours: Double?): ScoreResult {
    val newest = mainSleeps.lastOrNull() ?: return combine(emptyList())
    return combine(
        listOf(
            compared(ScoreInput.Hrv, HRV_WEIGHT, mainSleeps, NightMetric.Hrv, SubScore.HigherIsBetter),
            compared(ScoreInput.RestingHr, RHR_WEIGHT, mainSleeps, NightMetric.RestingHr, SubScore.LowerIsBetter),
            asleep(ASLEEP_WEIGHT, newest, sleepNeedHours),
            compared(
                ScoreInput.SkinTemperature,
                TEMPERATURE_WEIGHT,
                mainSleeps,
                NightMetric.SkinTemperature,
                SubScore.UsualIsBest,
            ),
            compared(
                ScoreInput.BreathingRate,
                BREATHING_WEIGHT,
                mainSleeps,
                NightMetric.BreathingRate,
                SubScore.UsualIsBest,
            ),
        ),
    )
}

private const val HRV_WEIGHT = 35
private const val RHR_WEIGHT = 25
private const val ASLEEP_WEIGHT = 20
private const val TEMPERATURE_WEIGHT = 10
private const val BREATHING_WEIGHT = 10
