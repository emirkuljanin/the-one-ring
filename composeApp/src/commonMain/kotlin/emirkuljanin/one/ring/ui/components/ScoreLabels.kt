package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.scoring.Contributor
import emirkuljanin.one.ring.core.domain.scoring.NoScore
import emirkuljanin.one.ring.core.domain.scoring.ScoreInput
import emirkuljanin.one.ring.core.domain.scoring.ScoreResult
import emirkuljanin.one.ring.core.domain.scoring.rest
import emirkuljanin.one.ring.core.domain.trends.MIN_NIGHTS
import emirkuljanin.one.ring.core.domain.trends.NightMetric
import emirkuljanin.one.ring.core.domain.trends.newestNight
import kotlin.math.abs
import kotlin.math.roundToInt

// Wording that every one of our scores shares.

/**
 * @param question what the score answers, as in "How recovered you are".
 * @param night which night this is, or `null` where the screen already says so.
 * @param nights the scored night, and before it the ones it was compared with.
 * @param isNewest an older night doesn't get more nights to compare with.
 */
internal fun ScoreResult.toCard(
    title: String,
    question: String,
    night: String?,
    nights: List<Night>,
    isNewest: Boolean = true,
): ScoreCard {
    val value = value ?: return ScoreCard(title, night, DASH, noScore.message(isNewest))
    return ScoreCard(
        title = title,
        night = night,
        score = value.toString(),
        explanation = "$question, out of 100. ${usualNight()} it's $usual",
        movers = contributors
            .filter { it.roundedPoints != 0 }
            .sortedByDescending { abs(it.points ?: 0.0) }
            .map { Mover(it.input.label, it.detail(nights), signed(it.roundedPoints)) },
        notes = notes(),
    )
}

/**
 * Our Rest score for the last of [nights]. The ones before it say what's usual.
 * [night] and [isNewest] are as in [toCard].
 */
internal fun restCard(
    nights: List<Night>,
    sleepNeedHours: Double?,
    night: String?,
    isNewest: Boolean = true,
): ScoreCard = rest(nights, sleepNeedHours).toCard("Rest", "How good your sleep was", night, nights, isNewest)

/** For a screen that leaves "What moved it" to the [tab] about it. Without a score nothing is left out. */
internal fun ScoreCard.short(tab: String): ScoreCard = if (score == DASH) {
    this
} else {
    copy(movers = emptyList(), notes = notes.filter { it == LOW_CONFIDENCE } + "The $tab tab says what moved it")
}

private val Contributor.roundedPoints: Int get() = points?.roundToInt() ?: 0

/** Not "a usual night": whoever usually sleeps less than they need stays below it. */
private fun ScoreResult.usualNight(): String =
    if (contributors.any { it.input == ScoreInput.Asleep && it.points != null }) {
        "With enough sleep and everything else at your usual"
    } else {
        "With everything at your usual"
    }

private fun NoScore?.message(isNewest: Boolean): String = when (this) {
    is NoScore.TooFewNights -> "Not enough ${if (isNewest) "nights yet" else "nights before it"} ($nights/$MIN_NIGHTS)"
    NoScore.TooLittleMeasured, null -> "Too little was measured that night"
}

private fun ScoreResult.notes(): List<String> = buildList {
    if (contributors.all { it.roundedPoints == 0 }) {
        // Less than a point each can still add up to one.
        add(if (value == usual) "Nothing moved it" else "Only small changes, each less than a point")
    }
    val missing = contributors.filter { it.points == null }.map { it.input.label }
    if (missing.isNotEmpty()) add("Left out, for lack of data: ${missing.joinToString()}")
    if (isLowConfidence) add(LOW_CONFIDENCE)
}

private fun Contributor.detail(nights: List<Night>): String = when (input) {
    ScoreInput.Asleep -> "${minutesLabel(value)} of ${minutesLabel(reference)} needed"

    ScoreInput.Hrv -> nights.comparison(NightMetric.Hrv)

    ScoreInput.RestingHr -> nights.comparison(NightMetric.RestingHr)

    // On its own, a skin temperature reads like a fever thermometer. Only the change means something.
    ScoreInput.SkinTemperature -> nights.compared(NightMetric.SkinTemperature).comparison

    ScoreInput.BreathingRate -> nights.comparison(NightMetric.BreathingRate)

    ScoreInput.Efficiency -> nights.comparison(NightMetric.Efficiency)

    ScoreInput.DeepSleep -> nights.comparison(NightMetric.DeepSleep)

    ScoreInput.RemSleep -> nights.comparison(NightMetric.RemSleep)
}

private fun List<Night>.comparison(metric: NightMetric): String =
    compared(metric).let { "${it.value}, ${it.comparison}" }

private fun List<Night>.compared(metric: NightMetric) = newestNight(this, metric).compare(metric)

private val ScoreInput.label: String
    get() = when (this) {
        ScoreInput.Hrv -> "HRV"
        ScoreInput.RestingHr -> "Resting HR"
        ScoreInput.Asleep -> "Time asleep"
        ScoreInput.SkinTemperature -> "Skin temperature"
        ScoreInput.BreathingRate -> "Breathing rate"
        ScoreInput.Efficiency -> "Efficiency"
        ScoreInput.DeepSleep -> "Deep sleep"
        ScoreInput.RemSleep -> "REM sleep"
    }

private fun signed(points: Int): String = if (points > 0) "+$points" else "−${abs(points)}"

private const val LOW_CONFIDENCE = "Low confidence: there were few nights or measurements to go by"
