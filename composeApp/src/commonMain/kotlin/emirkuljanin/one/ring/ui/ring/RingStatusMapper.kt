package emirkuljanin.one.ring.ui.ring

import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.domain.model.Battery
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.model.TimedValue
import emirkuljanin.one.ring.core.domain.model.stretches
import emirkuljanin.one.ring.ui.charts.CurveModel
import emirkuljanin.one.ring.ui.charts.CurvePoint
import emirkuljanin.one.ring.ui.charts.ValueAxis
import emirkuljanin.one.ring.ui.components.DASH
import emirkuljanin.one.ring.ui.components.countLabel
import emirkuljanin.one.ring.ui.components.dayTicks
import emirkuljanin.one.ring.ui.components.fractionOf
import emirkuljanin.one.ring.ui.components.hourTicks
import emirkuljanin.one.ring.ui.components.lastSyncLabel
import emirkuljanin.one.ring.ui.components.percentLabel
import emirkuljanin.one.ring.ui.components.shortLabel
import emirkuljanin.one.ring.ui.components.whileReading
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.ring_battery_description
import emirkuljanin.one.ring.ui.resources.ring_none_yet
import emirkuljanin.one.ring.ui.resources.ring_not_synced
import emirkuljanin.one.ring.ui.resources.ring_time_unknown
import emirkuljanin.one.ring.ui.text.asUiText
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** An older reading gets the badge (docs/product.md → Battery). */
private val STALE_AFTER = 12.hours

/** The phone's clock may be this far behind. A reading from further ahead has a time that can't be right. */
private val CLOCK_TOLERANCE = 5.minutes

/** The ring logs a level every 10 to 60 minutes: a longer silence is a gap in the line. */
private val MAX_GAP = 2.hours

/** A shorter history has hours on its axis instead of days. */
private val DAYS_ON_AXIS_FROM = 2.days

/** From here on at least one hour label is well inside the chart. A shorter history isn't drawn. */
private val SHORTEST_HISTORY = 4.hours

/** Always the full range, so that the line's height is the level. */
private val percentAxis = ValueAxis(listOf(0, 25, 50, 75, 100))

@OptIn(ExperimentalTime::class)
internal fun SummaryState.toRingStatusUiState(now: Instant, timeZone: TimeZone): RingStatusUiState = when (this) {
    SummaryState.Loading -> RingStatusUiState.Loading

    // Not the wording of the other tabs: this card is on the Device tab itself.
    is SummaryState.NoData -> RingStatusUiState.Empty(
        when (reason) {
            NoDataReason.NotPaired -> uiText(Res.string.ring_none_yet)
            NoDataReason.NotSynced -> uiText(Res.string.ring_not_synced)
        },
    )

    is SummaryState.Failed -> RingStatusUiState.Error(error.whileReading())

    is SummaryState.Ready -> summary.toRingStatus(now, timeZone)
}

@OptIn(ExperimentalTime::class)
private fun Summary.toRingStatus(now: Instant, timeZone: TimeZone) = RingStatusUiState.Content(
    battery = battery?.toStatus(now, timeZone),
    serial = ring?.serialTail?.asUiText() ?: DASH,
    firmware = ring?.firmware?.asUiText() ?: DASH,
    storedEvents = countLabel(ring?.storedEvents),
)

@OptIn(ExperimentalTime::class)
private fun Battery.toStatus(now: Instant, timeZone: TimeZone): BatteryStatus {
    val at = recordedAt?.takeIf { it - now <= CLOCK_TOLERANCE }
    return BatteryStatus(
        level = percentLabel(percent.toDouble()),
        recorded = at?.let { lastSyncLabel(it, now, timeZone) } ?: uiText(Res.string.ring_time_unknown),
        isStale = at == null || now - at > STALE_AFTER,
        history = history.takeIf { it.span() >= SHORTEST_HISTORY }?.curve(timeZone),
    )
}

private fun List<TimedValue>.span(): Duration = if (isEmpty()) Duration.ZERO else (last().unixS - first().unixS).seconds

@OptIn(ExperimentalTime::class)
private fun List<TimedValue>.curve(timeZone: TimeZone): CurveModel {
    fun date(unixS: Long) = Instant.fromEpochSeconds(unixS).toLocalDateTime(timeZone).date.shortLabel()
    val start = first().unixS
    val end = last().unixS
    return CurveModel(
        stretches = stretches(MAX_GAP.inWholeSeconds).map { stretch ->
            stretch.map { CurvePoint((it.unixS - start).fractionOf(end - start), it.value.toFloat()) }
        },
        axis = percentAxis,
        ticks = if (end - start < DAYS_ON_AXIS_FROM.inWholeSeconds) {
            hourTicks(start, end, timeZone)
        } else {
            dayTicks(start, end, timeZone)
        },
        description = uiText(
            Res.string.ring_battery_description,
            date(start),
            date(end),
            percentLabel(minOf { it.value }),
            percentLabel(maxOf { it.value }),
        ),
    )
}
