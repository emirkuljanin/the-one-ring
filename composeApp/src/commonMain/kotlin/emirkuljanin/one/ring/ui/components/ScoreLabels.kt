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
import emirkuljanin.one.ring.core.domain.trends.NightMetric
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.input_active_calories
import emirkuljanin.one.ring.ui.resources.input_active_hours
import emirkuljanin.one.ring.ui.resources.input_asleep
import emirkuljanin.one.ring.ui.resources.input_efficiency
import emirkuljanin.one.ring.ui.resources.input_hrv
import emirkuljanin.one.ring.ui.resources.input_resting_hr
import emirkuljanin.one.ring.ui.resources.input_steps
import emirkuljanin.one.ring.ui.resources.metric_breathing_rate
import emirkuljanin.one.ring.ui.resources.metric_deep_sleep
import emirkuljanin.one.ring.ui.resources.metric_rem_sleep
import emirkuljanin.one.ring.ui.resources.metric_skin_temperature
import emirkuljanin.one.ring.ui.resources.score_all_usual
import emirkuljanin.one.ring.ui.resources.score_asleep_detail
import emirkuljanin.one.ring.ui.resources.score_day_not_over
import emirkuljanin.one.ring.ui.resources.score_enough_sleep
import emirkuljanin.one.ring.ui.resources.score_explanation
import emirkuljanin.one.ring.ui.resources.score_left_out
import emirkuljanin.one.ring.ui.resources.score_low_confidence_days
import emirkuljanin.one.ring.ui.resources.score_low_confidence_nights
import emirkuljanin.one.ring.ui.resources.score_motion
import emirkuljanin.one.ring.ui.resources.score_motion_question
import emirkuljanin.one.ring.ui.resources.score_nothing_moved
import emirkuljanin.one.ring.ui.resources.score_rest
import emirkuljanin.one.ring.ui.resources.score_rest_question
import emirkuljanin.one.ring.ui.resources.score_see_tab
import emirkuljanin.one.ring.ui.resources.score_small_changes
import emirkuljanin.one.ring.ui.resources.score_too_little_day
import emirkuljanin.one.ring.ui.resources.score_too_little_night
import emirkuljanin.one.ring.ui.resources.unit_hours
import emirkuljanin.one.ring.ui.resources.unit_steps
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.asUiText
import emirkuljanin.one.ring.ui.text.joined
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.StringResource
import kotlin.math.abs
import kotlin.math.roundToInt

// Wording that every one of our scores shares.

/**
 * @param question what the score answers, as in "How recovered you are".
 * @param date which night or day this is, or `null` where the screen already says so.
 * @param isNewest an older night or day doesn't get more of them to compare with.
 */
internal fun ScoreResult.toCard(
    title: StringResource,
    question: StringResource,
    date: UiText?,
    isNewest: Boolean = true,
    span: Span = Span.Night,
): ScoreCard {
    val value = value ?: return ScoreCard(uiText(title), date, DASH, noScore.message(isNewest, span))
    return ScoreCard(
        title = uiText(title),
        date = date,
        score = value.toString().asUiText(),
        explanation = uiText(Res.string.score_explanation, uiText(question), usualNight(), checkNotNull(usual)),
        movers = contributors
            .filter { it.roundedPoints != 0 }
            .sortedByDescending { abs(it.points ?: 0.0) }
            .map { Mover(uiText(it.input.label), it.detail(), signed(it.roundedPoints)) },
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
    date: UiText?,
    isNewest: Boolean = true,
): ScoreCard = rest(nights, sleepNeedHours)
    .toCard(Res.string.score_rest, Res.string.score_rest_question, date, isNewest)

/** Our Motion score for [day]. The earlier ones of [days] say what's usual. [date] is as in [toCard]. */
internal fun motionCard(days: List<ActivityDay>, day: LocalDate, date: UiText?): ScoreCard = motion(days, day)
    .toCard(
        Res.string.score_motion,
        Res.string.score_motion_question,
        date,
        isNewest = lastFullDay(days).let {
            it == null || day >= it
        },
        Span.Day,
    )

/** For a screen that leaves "What moved it" to the [tab] about it. When nothing did, there is nothing to point to. */
internal fun ScoreCard.short(tab: StringResource): ScoreCard = if (movers.isEmpty()) {
    this
} else {
    copy(movers = emptyList(), notes = notes + uiText(Res.string.score_see_tab, uiText(tab)))
}

private val Contributor.roundedPoints: Int get() = points?.roundToInt() ?: 0

/** Not "a usual night": whoever usually sleeps less than they need stays below it. */
private fun ScoreResult.usualNight(): UiText = uiText(
    if (contributors.any { it.input == ScoreInput.Asleep && it.points != null }) {
        Res.string.score_enough_sleep
    } else {
        Res.string.score_all_usual
    },
)

private fun NoScore?.message(isNewest: Boolean, span: Span): UiText = when (this) {
    is NoScore.TooFewEarlier -> notEnoughLabel(span, count, isNewest)

    NoScore.DayNotOver -> uiText(Res.string.score_day_not_over)

    NoScore.TooLittleMeasured, null -> uiText(
        if (span == Span.Night) Res.string.score_too_little_night else Res.string.score_too_little_day,
    )
}

private fun ScoreResult.notes(span: Span): List<UiText> = buildList {
    if (contributors.all { it.roundedPoints == 0 }) {
        // Less than a point each can still add up to one.
        add(uiText(if (value == usual) Res.string.score_nothing_moved else Res.string.score_small_changes))
    }
    val missing = contributors.filter { it.points == null }.map { uiText(it.input.label) }
    if (missing.isNotEmpty()) add(uiText(Res.string.score_left_out, missing.joined()))
    if (isLowConfidence) {
        val isNight = span == Span.Night
        add(uiText(if (isNight) Res.string.score_low_confidence_nights else Res.string.score_low_confidence_days))
    }
}

/** For an input that moved the score: it has a value, and something to compare it with. */
private fun Contributor.detail(): UiText {
    val change = vsUsualLabel(difference ?: 0.0, input::text)
    return when (input) {
        ScoreInput.Asleep -> uiText(Res.string.score_asleep_detail, minutesLabel(value), minutesLabel(reference))

        // On its own, a skin temperature reads like a fever thermometer. Only the change means something.
        ScoreInput.SkinTemperature -> change

        else -> listOf(input.text(value ?: 0.0), change).joined()
    }
}

/** With its unit. */
private fun ScoreInput.text(value: Double): UiText = when (this) {
    ScoreInput.Hrv -> NightMetric.Hrv.text(value)
    ScoreInput.RestingHr -> NightMetric.RestingHr.text(value)
    ScoreInput.Asleep -> shortMinutesLabel(value)
    ScoreInput.SkinTemperature -> NightMetric.SkinTemperature.text(value)
    ScoreInput.BreathingRate -> NightMetric.BreathingRate.text(value)
    ScoreInput.Efficiency -> NightMetric.Efficiency.text(value)
    ScoreInput.DeepSleep -> NightMetric.DeepSleep.text(value)
    ScoreInput.RemSleep -> NightMetric.RemSleep.text(value)
    ScoreInput.ActiveCalories -> kcalLabel(value.roundToInt())
    ScoreInput.Steps -> uiText(Res.string.unit_steps, countLabel(value.roundToInt()))
    ScoreInput.ActiveHours -> uiText(Res.string.unit_hours, value.roundToInt())
}

private val ScoreInput.label: StringResource
    get() = when (this) {
        ScoreInput.Hrv -> Res.string.input_hrv
        ScoreInput.RestingHr -> Res.string.input_resting_hr
        ScoreInput.Asleep -> Res.string.input_asleep
        ScoreInput.SkinTemperature -> Res.string.metric_skin_temperature
        ScoreInput.BreathingRate -> Res.string.metric_breathing_rate
        ScoreInput.Efficiency -> Res.string.input_efficiency
        ScoreInput.DeepSleep -> Res.string.metric_deep_sleep
        ScoreInput.RemSleep -> Res.string.metric_rem_sleep
        ScoreInput.ActiveCalories -> Res.string.input_active_calories
        ScoreInput.Steps -> Res.string.input_steps
        ScoreInput.ActiveHours -> Res.string.input_active_hours
    }

private fun signed(points: Int): String = if (points > 0) "+$points" else "−${abs(points)}"
