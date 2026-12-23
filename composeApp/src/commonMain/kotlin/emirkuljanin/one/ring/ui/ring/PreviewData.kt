package emirkuljanin.one.ring.ui.ring

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.SummaryState
import emirkuljanin.one.ring.core.domain.model.Battery
import emirkuljanin.one.ring.core.domain.model.RingInfo
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.model.TimedValue
import emirkuljanin.one.ring.ui.components.whileReading
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.ring_none_yet
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.datetime.TimeZone
import kotlin.time.Duration.Companion.hours
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Sample states for previews and UI tests. All values are synthetic. */
@OptIn(ExperimentalTime::class)
internal object RingStatusPreviewData {
    val now: Instant = Instant.fromEpochSeconds(1_797_584_400) // 2026-12-18 09:00 UTC
    private const val STEP_S = 1_800L
    private const val STEPS = 14 * 48
    private val ring = RingInfo("…1234", "2.9.1", 48_200)

    val empty: RingStatusUiState = RingStatusUiState.Empty(uiText(Res.string.ring_none_yet))
    val error: RingStatusUiState = RingStatusUiState.Error(
        RingError.Query("couldn't decode the summary").whileReading(),
    )
    val content: RingStatusUiState = state(battery(now - 3.hours))
    val stale: RingStatusUiState = state(battery(now - 13.hours))
    val undated: RingStatusUiState = state(Battery(63, recordedAt = null, history = emptyList()))
    val withoutBattery: RingStatusUiState = state(null)

    private fun state(battery: Battery?) = SummaryState.Ready(
        Summary(emptyList(), null, null, ring = ring, battery = battery),
        fromDemo = false,
    ).toRingStatusUiState(now, TimeZone.UTC)

    /** Charged once, nine days in, and silent for six hours. */
    private fun battery(newest: Instant): Battery {
        val history = (0..STEPS).filter { it !in 300..311 }.map { i ->
            val percent = if (i < 430) 96 - i * 0.17 else 100 - (i - 430) * 0.153
            TimedValue(newest.epochSeconds - (STEPS - i) * STEP_S, percent.toInt().toDouble())
        }
        return Battery(history.last().value.toInt(), newest, history)
    }
}
