package emirkuljanin.one.ring.core.domain.scoring

import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.trends.NightMetric
import emirkuljanin.one.ring.core.domain.trends.newestNight
import kotlin.math.roundToInt

// What our scores share: the sub-scores of their inputs, and the weighted mean (docs/scores.md → Score defaults).

/** An input before it's known which others are there to share the score with. [contributor] has no points yet. */
internal class Part(
    val contributor: Contributor,
    val usual: Double,
    val score: Double?,
)

internal fun compared(input: ScoreInput, weight: Int, nights: List<Night>, metric: NightMetric, sub: SubScore): Part {
    val point = newestNight(nights, metric)
    val contributor =
        Contributor(input, weight, point.value, point.baseline?.median, points = null, point.earlierNights)
    val difference = point.vsUsual
    val baseline = point.baseline
    val score = if (difference != null && baseline != null) sub.fromZ(difference / baseline.halfWidth) else null
    return Part(contributor, sub.usual, score)
}

/** @param needHours the target. Without one it's 8 hours. */
internal fun asleep(weight: Int, night: Night, needHours: Double?): Part {
    val need = (needHours ?: DEFAULT_NEED_HOURS) * MINUTES_PER_HOUR
    val contributor =
        Contributor(ScoreInput.Asleep, weight, night.asleepMin, need, points = null, earlierNights = null)
    val score = night.asleepMin?.let { (MAX_SCORE * it / need).coerceIn(0.0, MAX_SCORE) }
    return Part(contributor, SubScore.Target.usual, score)
}

/**
 * The weighted mean of what is there: a missing input leaves its weight to the others, and is never a zero.
 * A target alone must never reach [MIN_WEIGHT]: the confidence needs an input with a baseline.
 */
internal fun combine(parts: List<Part>): ScoreResult {
    val available = parts.filter { it.score != null }.sumOf { it.contributor.weight }
    if (available < MIN_WEIGHT) {
        return ScoreResult(null, null, confidence = 0.0, parts.map { it.contributor }, whyNone(parts, available))
    }
    val contributors = parts.map { part ->
        val share = part.contributor.weight.toDouble() / available
        part.contributor.copy(points = part.score?.let { share * (it - part.usual) })
    }
    val usual = parts.filter { it.score != null }.sumOf { it.contributor.weight * it.usual } / available
    val nights = contributors.filter { it.points != null }.mapNotNull { it.earlierNights }.min()
    return ScoreResult(
        value = (usual + contributors.sumOf { it.points ?: 0.0 }).roundToInt(),
        usual = usual.roundToInt(),
        confidence = available / ALL_WEIGHTS * (nights / FULL_HISTORY_NIGHTS).coerceAtMost(1.0),
        contributors = contributors,
    )
}

/** Which input brings the weight to [MIN_WEIGHT], when those with the most nights get their baseline first. */
private fun whyNone(parts: List<Part>, available: Int): NoScore {
    var weight = available
    val last = parts.filter { it.score == null && it.contributor.value != null }
        .map { it.contributor }
        .sortedByDescending { it.earlierNights }
        .firstOrNull {
            weight += it.weight
            weight >= MIN_WEIGHT
        }
    return last?.earlierNights?.let(NoScore::TooFewNights) ?: NoScore.TooLittleMeasured
}

private const val ALL_WEIGHTS = 100.0

/** Less than half of the inputs is no score. */
private const val MIN_WEIGHT = 50
private const val FULL_HISTORY_NIGHTS = 14.0
private const val DEFAULT_NEED_HOURS = 8.0
private const val MINUTES_PER_HOUR = 60
