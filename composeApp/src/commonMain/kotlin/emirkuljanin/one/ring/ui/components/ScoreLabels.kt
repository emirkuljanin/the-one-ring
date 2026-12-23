package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.core.domain.model.ActivityDay
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.scoring.Contributor
import emirkuljanin.one.ring.core.domain.scoring.NoScore
import emirkuljanin.one.ring.core.domain.scoring.ScoreInput
import emirkuljanin.one.ring.core.domain.scoring.ScoreResult
import emirkuljanin.one.ring.core.domain.scoring.lastFullDay
import emirkuljanin.one.ring.core.domain.scoring.motion
import emirkuljanin.one.ring.core.domain.scoring.rest
import emirkuljanin.one.ring.core.domain.trends.MIN_EARLIER
import emirkuljanin.one.ring.core.domain.trends.NightMetric
import kotlinx.datetime.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt

// Wording that every one of our scores shares.

/** What a score is about, and compared with. */
internal enum class ScoreSpan(
    val plural: String,
    val thatOne: String,
) {
    Night("nights", "that night"),
    Day("days", "that day"),
}

/**
 * @param question what the score answers, as in "How recovered you are".
 * @param date which night or day this is, or `null` where the screen already says so.
 * @param isNewest an older night or day doesn't get more of them to compare with.
 */
internal fun ScoreResult.toCard(
    title: String,
    question: String,
    date: String?,
    isNewest: Boolean = true,
    span: ScoreSpan = ScoreSpan.Night,
): ScoreCard {
    val value = value ?: return ScoreCard(title, date, DASH, noScore.message(isNewest, span))
    return ScoreCard(
        title = title,
        date = date,
        score = value.toString(),
        explanation = "$question, out of 100. ${usualNight()} it's $usual",
        movers = contributors
            .filter { it.roundedPoints != 0 }
            .sortedByDescending { abs(it.points ?: 0.0) }
            .map { Mover(it.input.label, it.detail(), signed(it.roundedPoints)) },
        notes = notes(span),
    )
}

/**
 * Our Rest score for the last of [nights]. The ones before it say what's usual.
 * [date] and [isNewest] are as in [toCard].
 */
internal fun restCard(
    nights: List<Night>,
    sleepNeedHours: Double?,
    date: String?,
    isNewest: Boolean = true,
): ScoreCard = rest(nights, sleepNeedHours).toCard("Rest", "How good your sleep was", date, isNewest)

/** Our Motion score for [day]. The earlier ones of [days] say what's usual. [date] is as in [toCard]. */
internal fun motionCard(days: List<ActivityDay>, day: LocalDate, date: String?): ScoreCard = motion(days, day)
    .toCard(
        "Motion",
        "How active you were",
        date,
        isNewest = lastFullDay(days).let {
            it == null || day >= it
        },
        ScoreSpan.Day,
    )

/** For a screen that leaves "What moved it" to the [tab] about it. When nothing did, there is nothing to point to. */
internal fun ScoreCard.short(tab: String): ScoreCard =
    if (movers.isEmpty()) this else copy(movers = emptyList(), notes = notes + "The $tab tab says what moved it")

private val Contributor.roundedPoints: Int get() = points?.roundToInt() ?: 0

/** Not "a usual night": whoever usually sleeps less than they need stays below it. */
private fun ScoreResult.usualNight(): String =
    if (contributors.any { it.input == ScoreInput.Asleep && it.points != null }) {
        "With enough sleep and everything else at your usual"
    } else {
        "With everything at your usual"
    }

private fun NoScore?.message(isNewest: Boolean, span: ScoreSpan): String = when (this) {
    is NoScore.TooFewEarlier ->
        "Not enough ${span.plural} ${if (isNewest) "yet" else "before it"} ($count/$MIN_EARLIER)"

    NoScore.DayNotOver -> "Needs data from a later day, to be sure this one is complete"

    NoScore.TooLittleMeasured, null -> "Too little was measured ${span.thatOne}"
}

private fun ScoreResult.notes(span: ScoreSpan): List<String> = buildList {
    if (contributors.all { it.roundedPoints == 0 }) {
        // Less than a point each can still add up to one.
        add(if (value == usual) "Nothing moved it" else "Only small changes, each less than a point")
    }
    val missing = contributors.filter { it.points == null }.map { it.input.label }
    if (missing.isNotEmpty()) add("Left out, for lack of data: ${missing.joinToString()}")
    if (isLowConfidence) add("Low confidence: there were few ${span.plural} or measurements to go by")
}

/** For an input that moved the score: it has a value, and something to compare it with. */
private fun Contributor.detail(): String {
    val change = vsUsualLabel(difference ?: 0.0, input::text)
    return when (input) {
        ScoreInput.Asleep -> "${minutesLabel(value)} of ${minutesLabel(reference)} needed"

        // On its own, a skin temperature reads like a fever thermometer. Only the change means something.
        ScoreInput.SkinTemperature -> change

        else -> "${input.text(value ?: 0.0)}, $change"
    }
}

/** With its unit. */
private fun ScoreInput.text(value: Double): String = when (this) {
    ScoreInput.Hrv -> NightMetric.Hrv.text(value)
    ScoreInput.RestingHr -> NightMetric.RestingHr.text(value)
    ScoreInput.Asleep -> shortMinutesLabel(value)
    ScoreInput.SkinTemperature -> NightMetric.SkinTemperature.text(value)
    ScoreInput.BreathingRate -> NightMetric.BreathingRate.text(value)
    ScoreInput.Efficiency -> NightMetric.Efficiency.text(value)
    ScoreInput.DeepSleep -> NightMetric.DeepSleep.text(value)
    ScoreInput.RemSleep -> NightMetric.RemSleep.text(value)
    ScoreInput.ActiveCalories -> kcalLabel(value.roundToInt())
    ScoreInput.Steps -> "${countLabel(value.roundToInt())} steps"
    ScoreInput.ActiveHours -> "${value.roundToInt()} h"
}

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
        ScoreInput.ActiveCalories -> "Active calories"
        ScoreInput.Steps -> "Steps"
        ScoreInput.ActiveHours -> "Active hours"
    }

private fun signed(points: Int): String = if (points > 0) "+$points" else "−${abs(points)}"
