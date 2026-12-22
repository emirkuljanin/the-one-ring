package emirkuljanin.one.ring.ui.today

import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.scoring.Contributor
import emirkuljanin.one.ring.core.domain.scoring.NoScore
import emirkuljanin.one.ring.core.domain.scoring.ScoreInput
import emirkuljanin.one.ring.core.domain.scoring.ScoreResult
import emirkuljanin.one.ring.core.domain.scoring.recharge
import emirkuljanin.one.ring.core.domain.trends.MIN_NIGHTS
import emirkuljanin.one.ring.core.domain.trends.NightMetric
import emirkuljanin.one.ring.core.domain.trends.newestNight
import emirkuljanin.one.ring.ui.components.DASH
import emirkuljanin.one.ring.ui.components.compare
import emirkuljanin.one.ring.ui.components.minutesLabel
import emirkuljanin.one.ring.ui.components.nightTitle
import kotlinx.datetime.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun Summary.rechargeCard(newest: Night, today: LocalDate): RechargeCard {
    val score = recharge()
    val night = nightTitle(newest.wakeDate, today)
    if (score.value == null) return RechargeCard(night, DASH, score.noScore.message())
    return RechargeCard(
        night = night,
        score = score.value.toString(),
        explanation = "How recovered you are, out of 100. ${score.usualNight()} it's ${score.usual}",
        movers = score.contributors
            .filter { it.roundedPoints != 0 }
            .sortedByDescending { abs(it.points ?: 0.0) }
            .map { Mover(it.input.label, detail(it), signed(it.roundedPoints)) },
        notes = score.notes(),
    )
}

private val Contributor.roundedPoints: Int get() = points?.roundToInt() ?: 0

/** Not "a usual night": whoever usually sleeps less than they need stays below it. */
private fun ScoreResult.usualNight(): String =
    if (contributors.any { it.input == ScoreInput.Asleep && it.points != null }) {
        "With enough sleep and the rest at your usual"
    } else {
        "With everything at your usual"
    }

private fun NoScore?.message(): String = when (this) {
    is NoScore.TooFewNights -> "Not enough nights yet ($nights/$MIN_NIGHTS)"
    NoScore.TooLittleMeasured, null -> "Too little was measured that night"
}

private fun ScoreResult.notes(): List<String> = buildList {
    if (contributors.all { it.roundedPoints == 0 }) {
        // Less than a point each can still add up to one.
        add(if (value == usual) "Nothing moved it" else "Only small changes, each less than a point")
    }
    val missing = contributors.filter { it.points == null }.map { it.input.label }
    if (missing.isNotEmpty()) add("Left out, for lack of data: ${missing.joinToString()}")
    if (isLowConfidence) add("Low confidence: it gets better with more nights and more measurements")
}

private fun Summary.detail(contributor: Contributor): String = when (contributor.input) {
    ScoreInput.Hrv -> comparison(NightMetric.Hrv, withValue = true)

    ScoreInput.RestingHr -> comparison(NightMetric.RestingHr, withValue = true)

    ScoreInput.Asleep -> "${minutesLabel(contributor.value)} of ${minutesLabel(contributor.reference)} needed"

    // On its own, a skin temperature reads like a fever thermometer. Only the change means something.
    ScoreInput.SkinTemperature -> comparison(NightMetric.SkinTemperature, withValue = false)

    ScoreInput.BreathingRate -> comparison(NightMetric.BreathingRate, withValue = true)
}

private fun Summary.comparison(metric: NightMetric, withValue: Boolean): String {
    val compared = newestNight(mainSleeps, metric).compare(metric)
    return if (withValue) "${compared.value}, ${compared.comparison}" else compared.comparison
}

private val ScoreInput.label: String
    get() = when (this) {
        ScoreInput.Hrv -> "HRV"
        ScoreInput.RestingHr -> "Resting HR"
        ScoreInput.Asleep -> "Time asleep"
        ScoreInput.SkinTemperature -> "Skin temperature"
        ScoreInput.BreathingRate -> "Breathing rate"
    }

private fun signed(points: Int): String = if (points > 0) "+$points" else "−${abs(points)}"
