package emirkuljanin.one.ring.ui.heart.live

import emirkuljanin.one.ring.core.domain.trends.LivePulse
import emirkuljanin.one.ring.ui.text.UiText
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark

/** How long the ring listens for beats (`rust/ring-bridge/src/live.rs`). */
internal val LIVE_DURATION = 60.seconds

/** Heart → "Live heart rate" (docs/product.md). */
sealed interface LiveHeartRateUiState {
    /** No ring is linked, and no demo data. */
    data object Hidden : LiveHeartRateUiState

    /** @param ring the serial's last 4, "…1234" */
    data class Ready(
        val ring: String,
        val problem: UiText? = null,
    ) : LiveHeartRateUiState

    data object Connecting : LiveHeartRateUiState

    /**
     * @param pulse in bpm, or null until there are enough beats
     * @param isEnding stopped by the user: the ring is being put back
     */
    data class Measuring(
        val startedAt: TimeMark,
        val beats: List<LiveBeat> = emptyList(),
        val pulse: Int? = null,
        val isEnding: Boolean = false,
    ) : LiveHeartRateUiState

    /**
     * @param rings one per few seconds, from first to last: 0 for the slowest pulse of the measurement, up to 1. Null
     *   leaves a place empty: too few beats
     * @param measuredAt "14:32"
     */
    data class Result(
        val ring: String,
        val pulse: LivePulse,
        val rings: List<Float?>,
        val measuredAt: String,
        val problem: UiText? = null,
    ) : LiveHeartRateUiState
}

/** @param at when the beat arrived, counted from the start */
data class LiveBeat(
    val at: Duration,
    val intervalMs: Int,
)
