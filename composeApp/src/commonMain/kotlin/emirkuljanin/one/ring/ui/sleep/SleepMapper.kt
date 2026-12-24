package emirkuljanin.one.ring.ui.sleep

import emirkuljanin.one.ring.core.domain.model.Hypnogram
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.SleepStage
import emirkuljanin.one.ring.core.domain.model.StageMinutes
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.trends.NightSlot
import emirkuljanin.one.ring.core.domain.trends.nightWindow
import emirkuljanin.one.ring.ui.charts.Bar
import emirkuljanin.one.ring.ui.charts.BarsModel
import emirkuljanin.one.ring.ui.charts.HypnogramModel
import emirkuljanin.one.ring.ui.charts.HypnogramSegment
import emirkuljanin.one.ring.ui.charts.label
import emirkuljanin.one.ring.ui.components.DASH
import emirkuljanin.one.ring.ui.components.DayOption
import emirkuljanin.one.ring.ui.components.DayPicker
import emirkuljanin.one.ring.ui.components.clockLabel
import emirkuljanin.one.ring.ui.components.fractionOf
import emirkuljanin.one.ring.ui.components.hourTicks
import emirkuljanin.one.ring.ui.components.minutesLabel
import emirkuljanin.one.ring.ui.components.nightTitle
import emirkuljanin.one.ring.ui.components.percentLabel
import emirkuljanin.one.ring.ui.components.restCard
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.sleep_hypnogram_description
import emirkuljanin.one.ring.ui.resources.sleep_no_hypnogram
import emirkuljanin.one.ring.ui.resources.sleep_no_stages
import emirkuljanin.one.ring.ui.resources.sleep_parts_unknown
import emirkuljanin.one.ring.ui.resources.sleep_stages_estimated
import emirkuljanin.one.ring.ui.resources.sleep_trend_both
import emirkuljanin.one.ring.ui.resources.sleep_trend_complete
import emirkuljanin.one.ring.ui.resources.sleep_trend_description
import emirkuljanin.one.ring.ui.resources.sleep_trend_empty
import emirkuljanin.one.ring.ui.resources.sleep_trend_partial
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.asUiText
import emirkuljanin.one.ring.ui.text.joined
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.math.ceil

/** The stages that count as sleep, in the order they stack from the bottom. */
internal val asleepStages = listOf(SleepStage.Deep, SleepStage.Light, SleepStage.Rem)

private const val PICKER_NIGHTS = 60
private const val TREND_NIGHTS = 14
private val NO_RECENT_STAGES = uiText(Res.string.sleep_trend_empty, TREND_NIGHTS)
private const val MINUTES_PER_HOUR = 60f
private const val GRID_EVERY_HOURS = 4
private const val MIN_AXIS_HOURS = 8f

/** There must be a main sleep. A [picked] date without a night falls back to the newest. */
internal fun sleepContent(
    summary: Summary,
    picked: LocalDate?,
    today: LocalDate,
    timeZone: TimeZone,
): SleepUiState.Content {
    val mainSleeps = summary.mainSleeps
    val nights = mainSleeps.takeLast(PICKER_NIGHTS).reversed()
    val index = nights.indexOfFirst { it.wakeDate == picked }.coerceAtLeast(0)
    val upToPicked = mainSleeps.dropLast(index)
    return SleepUiState.Content(
        picker = DayPicker(nights.map { DayOption(it.wakeDate, nightTitle(it.wakeDate, today)) }, index),
        night = nights[index].toDetails(timeZone),
        rest = restCard(upToPicked, summary.sleepNeedHours, date = null, isNewest = index == 0),
        trend = sleepTrend(nightWindow(mainSleeps, today, TREND_NIGHTS), nights[index].wakeDate),
        temperature = temperatureTrend(mainSleeps, upToPicked, today),
    )
}

private fun Night.toDetails(timeZone: TimeZone): NightDetails {
    val minutes = stageMinutes
    return NightDetails(
        asleep = minutesLabel(asleepMin),
        inBed = minutesLabel(inBedMin),
        efficiency = percentLabel(efficiencyPct),
        bedtime = startUnixS?.let { clockLabel(it, timeZone).asUiText() } ?: DASH,
        wakeTime = endUnixS?.let { clockLabel(it, timeZone).asUiText() } ?: DASH,
        hypnogram = hypnogram?.toModel(minutes, timeZone),
        stages = minutes?.let { m ->
            SleepStage.entries.map { StageTotal(it, minutesLabel(m[it]), percentLabel(m.sharePct(it))) }
        }.orEmpty(),
        note = when {
            minutes == null -> uiText(Res.string.sleep_no_stages)
            hypnogram == null -> uiText(Res.string.sleep_no_hypnogram)
            !minutes.isComplete -> uiText(Res.string.sleep_parts_unknown)
            stagesEstimated -> uiText(Res.string.sleep_stages_estimated)
            else -> null
        },
    )
}

private fun Hypnogram.toModel(minutes: StageMinutes?, timeZone: TimeZone): HypnogramModel {
    val end = startUnixS + durationS
    val totals = SleepStage.entries.map { listOf(uiText(it.label), minutesLabel(minutes?.get(it))).joined(" ") }
    return HypnogramModel(
        segments = runs().map {
            HypnogramSegment(it.stage, it.fromS.fractionOf(durationS), it.toS.fractionOf(durationS))
        },
        ticks = hourTicks(startUnixS, end, timeZone),
        description = uiText(
            Res.string.sleep_hypnogram_description,
            clockLabel(startUnixS, timeZone),
            clockLabel(end, timeZone),
            totals.joined(),
        ),
    )
}

private fun sleepTrend(window: List<NightSlot>, selected: LocalDate): SleepTrend {
    val stages = window.map { it.night?.stageMinutes }
    val longestHours = (stages.maxOfOrNull { it?.asleep ?: 0.0 } ?: 0.0).toFloat() / MINUTES_PER_HOUR
    val max = ceil(longestHours).coerceAtLeast(MIN_AXIS_HOURS)
    return SleepTrend(
        dates = window.map { it.wakeDate },
        emptyNote = NO_RECENT_STAGES.takeIf { stages.all { it == null } },
        bars = BarsModel(
            bars = window.zip(stages) { slot, minutes ->
                Bar(
                    label = "${slot.wakeDate.day}",
                    values = minutes?.let { m -> asleepStages.map { m[it].toFloat() / MINUTES_PER_HOUR } }.orEmpty(),
                    partial = minutes?.isComplete == false,
                )
            },
            max = max,
            gridlines = (0..max.toInt() step GRID_EVERY_HOURS).toList(),
            selected = window.indexOfFirst { it.wakeDate == selected }.takeIf { it >= 0 },
            description = trendDescription(stages.filterNotNull()),
        ),
    )
}

private fun trendDescription(nights: List<StageMinutes>): UiText {
    if (nights.isEmpty()) return NO_RECENT_STAGES
    val (complete, partial) = nights.partition { it.isComplete }
    val asleep = complete.map { it.asleep }
    val parts = listOfNotNull(
        asleep.takeIf { it.isNotEmpty() }?.let {
            uiText(Res.string.sleep_trend_complete, it.size, minutesLabel(it.min()), minutesLabel(it.max()))
        },
        partial.takeIf { it.isNotEmpty() }?.let { uiText(Res.string.sleep_trend_partial, it.size) },
    )
    val counts = parts.singleOrNull() ?: uiText(Res.string.sleep_trend_both, parts.first(), parts.last())
    return uiText(Res.string.sleep_trend_description, TREND_NIGHTS, counts)
}
