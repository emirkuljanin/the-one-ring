package emirkuljanin.one.ring.ui.sleep

import emirkuljanin.one.ring.core.domain.model.Hypnogram
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.SleepStage
import emirkuljanin.one.ring.core.domain.model.StageMinutes
import emirkuljanin.one.ring.core.domain.trends.NightSlot
import emirkuljanin.one.ring.core.domain.trends.nightWindow
import emirkuljanin.one.ring.ui.charts.AxisTick
import emirkuljanin.one.ring.ui.charts.Bar
import emirkuljanin.one.ring.ui.charts.BarsModel
import emirkuljanin.one.ring.ui.charts.HypnogramModel
import emirkuljanin.one.ring.ui.charts.HypnogramSegment
import emirkuljanin.one.ring.ui.charts.label
import emirkuljanin.one.ring.ui.components.DASH
import emirkuljanin.one.ring.ui.components.clockLabel
import emirkuljanin.one.ring.ui.components.minutesLabel
import emirkuljanin.one.ring.ui.components.nightTitle
import emirkuljanin.one.ring.ui.components.percentLabel
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.ceil
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** The stages that count as sleep, in the order they stack from the bottom. */
internal val asleepStages = listOf(SleepStage.Deep, SleepStage.Light, SleepStage.Rem)

private const val PICKER_NIGHTS = 60
private const val TREND_NIGHTS = 14
private const val NO_RECENT_STAGES = "No nights with sleep stages in the last $TREND_NIGHTS"
private const val SECONDS_PER_HOUR = 3600L
private const val MINUTES_PER_HOUR = 60f
private const val TICK_EVERY_HOURS = 2
private const val GRID_EVERY_HOURS = 4
private const val MIN_AXIS_HOURS = 8f

/** [mainSleeps] is oldest first and not empty. A [picked] date without a night falls back to the newest. */
internal fun sleepContent(
    mainSleeps: List<Night>,
    picked: LocalDate?,
    today: LocalDate,
    timeZone: TimeZone,
): SleepUiState.Content {
    val nights = mainSleeps.takeLast(PICKER_NIGHTS).reversed()
    val index = nights.indexOfFirst { it.wakeDate == picked }.coerceAtLeast(0)
    return SleepUiState.Content(
        picker = NightPicker(nights.map { NightOption(it.wakeDate, nightTitle(it.wakeDate, today)) }, index),
        night = nights[index].toDetails(timeZone),
        trend = sleepTrend(nightWindow(mainSleeps, today, TREND_NIGHTS), nights[index].wakeDate),
    )
}

private fun Night.toDetails(timeZone: TimeZone): NightDetails {
    val minutes = stageMinutes
    return NightDetails(
        asleep = minutesLabel(asleepMin),
        inBed = minutesLabel(inBedMin),
        efficiency = percentLabel(efficiencyPct),
        bedtime = startUnixS?.let { clockLabel(it, timeZone) } ?: DASH,
        wakeTime = endUnixS?.let { clockLabel(it, timeZone) } ?: DASH,
        hypnogram = hypnogram?.toModel(minutes, timeZone),
        stages = minutes?.let { m ->
            SleepStage.entries.map { StageTotal(it, minutesLabel(m[it]), percentLabel(m.sharePct(it))) }
        }.orEmpty(),
        note = when {
            minutes == null -> "No sleep stages for this night"
            hypnogram == null -> "No stages over time for this night"
            !minutes.isComplete -> "Parts of this night have no sleep stage"
            else -> null
        },
    )
}

private fun Hypnogram.toModel(minutes: StageMinutes?, timeZone: TimeZone): HypnogramModel {
    val end = startUnixS + durationS
    val totals = minutes?.let { m -> SleepStage.entries.joinToString { "${it.label} ${minutesLabel(m[it])}" } }
    return HypnogramModel(
        segments = runs().map {
            HypnogramSegment(it.stage, it.fromS.fractionOf(durationS), it.toS.fractionOf(durationS))
        },
        ticks = hourTicks(startUnixS, end, timeZone),
        description = "Sleep stages from ${clockLabel(startUnixS, timeZone)} to ${clockLabel(end, timeZone)}: $totals",
    )
}

/** Every second full hour on the wall clock, also in time zones that are off by half an hour. */
@OptIn(ExperimentalTime::class)
private fun hourTicks(start: Long, end: Long, timeZone: TimeZone): List<AxisTick> {
    fun local(unixS: Long) = Instant.fromEpochSeconds(unixS).toLocalDateTime(timeZone)
    val intoHour = local(start).let { it.minute * MINUTES_PER_HOUR.toLong() + it.second }
    val firstFullHour = start + (SECONDS_PER_HOUR - intoHour) % SECONDS_PER_HOUR
    return (firstFullHour..end step SECONDS_PER_HOUR)
        .filter { local(it).hour % TICK_EVERY_HOURS == 0 }
        .map { AxisTick(clockLabel(it, timeZone), (it - start).fractionOf(end - start)) }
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

private fun trendDescription(nights: List<StageMinutes>): String {
    if (nights.isEmpty()) return NO_RECENT_STAGES
    val (complete, partial) = nights.partition { it.isComplete }
    val asleep = complete.map { it.asleep }
    val parts = listOfNotNull(
        asleep.takeIf { it.isNotEmpty() }
            ?.let { "${it.size} with data, from ${minutesLabel(it.min())} to ${minutesLabel(it.max())}" },
        partial.takeIf { it.isNotEmpty() }?.let { "${it.size} with parts missing" },
    )
    return "Time asleep in the last $TREND_NIGHTS nights: " + parts.joinToString(", and ")
}

private fun Long.fractionOf(whole: Long): Float = (toDouble() / whole).toFloat()
