package emirkuljanin.one.ring.ui.today

import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.scoring.Contributor
import emirkuljanin.one.ring.core.domain.scoring.MIN_WEIGHT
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
    if (score.value == null) return RechargeCard(night, DASH, score.whyThereIsNone())
    return RechargeCard(
        night = night,
        score = score.value.toString(),
        explanation = "How recovered you are, out of 100. With everything at your usual it's ${score.usual}",
        movers = score.contributors
            .filter { it.roundedPoints != 0 }
            .sortedByDescending { abs(it.points ?: 0.0) }
            .map { Mover(it.input.label, detail(it), signed(it.roundedPoints)) },
        notes = score.notes(),
    )
}

private val Contributor.roundedPoints: Int get() = points?.roundToInt() ?: 0

/** Too few nights, or too few values. Only the first goes away by itself. */
private fun ScoreResult.whyThereIsNone(): String {
    val waiting = contributors.filter { it.value != null && it.reference == null }
    val measured = contributors.filter { it.value != null }.sumOf { it.weight }
    val nights = waiting.mapNotNull { it.earlierNights }.maxOrNull()
    return if (measured >= MIN_WEIGHT && nights != null) {
        "Not enough nights yet ($nights/$MIN_NIGHTS)"
    } else {
        "Too little was measured that night"
    }
}

private fun ScoreResult.notes(): List<String> = buildList {
    if (contributors.all { it.roundedPoints == 0 }) add("Nothing moved it: everything was close to your usual")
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
