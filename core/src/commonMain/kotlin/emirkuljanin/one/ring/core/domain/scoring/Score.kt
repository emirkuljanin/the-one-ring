package emirkuljanin.one.ring.core.domain.scoring

import emirkuljanin.one.ring.core.domain.trends.MIN_EARLIER
import kotlin.math.abs

/**
 * One of our own scores, 0 to 100 (docs/scores.md).
 *
 * @property value `null` when too little was measured, or there are too few earlier nights or days to compare with.
 * @property usual what the same inputs give when each of them is exactly as usual, and a target is reached. `null` like
 *   [value].
 * @property confidence 0 to 1: how much was measured, and compared with how many nights or days.
 */
data class ScoreResult(
    val value: Int?,
    val usual: Int?,
    val confidence: Double,
    val contributors: List<Contributor>,
    /** Why there is no [value]. `null` when there is one. */
    val noScore: NoScore? = null,
) {
    val isLowConfidence: Boolean get() = confidence < LOW_CONFIDENCE
}

/** Why a score is missing. */
sealed interface NoScore {
    /** It comes by itself. [count] of the [MIN_EARLIER] earlier nights or days are there for the input it waits for. */
    data class TooFewEarlier(val count: Int) : NoScore

    data object TooLittleMeasured : NoScore

    /** Half a day can't be compared with whole ones, and only data from a later day shows that this one is whole. */
    data object DayNotOver : NoScore
}

/** One input of a score. */
data class Contributor(
    val input: ScoreInput,
    /** In % of the whole score. */
    val weight: Int,
    /** `null` when it wasn't measured. */
    val value: Double?,
    /** What [value] is compared with: the baseline, or the target. `null` while there is none. */
    val reference: Double?,
    /** How far this input moved the score away from [ScoreResult.usual]. `null` when it isn't part of the score. */
    val points: Double?,
    /** How many nights or days it was compared with. `null` for an input with a target. */
    val earlier: Int?,
) {
    /** The value minus what it's compared with. */
    val difference: Double? get() = if (value != null && reference != null) value - reference else null
}

/** In the units of the domain model: ms, bpm, minutes, °C, breaths a minute, %, kcal, steps, hours. */
enum class ScoreInput {
    Hrv,
    RestingHr,
    Asleep,
    SkinTemperature,
    BreathingRate,
    Efficiency,
    DeepSleep,
    RemSleep,
    ActiveCalories,
    Steps,
    ActiveHours,
}

/** How an input turns into 0 to 100 (docs/scores.md → Score defaults). [usual] is its result when all is as usual. */
internal enum class SubScore(val usual: Double) {
    HigherIsBetter(usual = 75.0),
    LowerIsBetter(usual = 75.0),

    /** Any change from the usual lowers it. */
    UsualIsBest(usual = 90.0),

    /** Reaching the target gives all of it. */
    Target(usual = 100.0),
    ;

    /** From the distance to the baseline in standard deviations. */
    fun fromZ(z: Double): Double = when (this) {
        HigherIsBetter -> usual + POINTS_PER_SIGMA * z
        LowerIsBetter -> usual - POINTS_PER_SIGMA * z
        UsualIsBest -> usual - POINTS_PER_SIGMA_AWAY * abs(z)
        Target -> error("a target has no baseline")
    }.coerceIn(0.0, MAX_SCORE)
}

internal const val MAX_SCORE = 100.0
private const val LOW_CONFIDENCE = 0.6
private const val POINTS_PER_SIGMA = 12.5
private const val POINTS_PER_SIGMA_AWAY = 20.0
