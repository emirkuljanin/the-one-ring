package emirkuljanin.one.ring.ui.heart.live

import emirkuljanin.one.ring.core.domain.trends.livePulse
import emirkuljanin.one.ring.core.domain.trends.pulseNow
import emirkuljanin.one.ring.ui.heart.live.LiveHeartRateUiState.Measuring
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.live_not_put_back
import emirkuljanin.one.ring.ui.resources.live_too_few
import emirkuljanin.one.ring.ui.text.uiText
import kotlin.math.sin
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark

/** Sample states for previews and UI tests. All values are synthetic. */
internal object LiveHeartRatePreviewData {
    private const val RING = "…1234"

    /** A start that always lies [elapsed] back, so a picture never changes. */
    private class StoppedClock(private val elapsed: Duration) : TimeMark {
        override fun elapsedNow(): Duration = elapsed
    }

    val ready: LiveHeartRateUiState = LiveHeartRateUiState.Ready(RING)
    val tooFew: LiveHeartRateUiState = LiveHeartRateUiState.Ready(RING, uiText(Res.string.live_too_few))
    val searching: LiveHeartRateUiState = Measuring(StoppedClock(2.seconds))
    val measuring: LiveHeartRateUiState = beats(until = 38.seconds).let {
        Measuring(StoppedClock(38.seconds), it, it.heartBeats().pulseNow())
    }

    /** No beat for the last ten seconds. */
    val lost: LiveHeartRateUiState = (measuring as Measuring).copy(startedAt = StoppedClock(48.seconds))
    val ending: LiveHeartRateUiState = (measuring as Measuring).copy(isEnding = true)
    val result: LiveHeartRateUiState = result(problem = false)
    val notPutBack: LiveHeartRateUiState = result(problem = true)

    private fun result(problem: Boolean): LiveHeartRateUiState {
        val beats = beats(until = 60.seconds)
        return LiveHeartRateUiState.Result(
            RING,
            checkNotNull(beats.heartBeats().livePulse()),
            beats.toRings(),
            measuredAt = "14:32",
            problem = uiText(Res.string.live_not_put_back).takeIf { problem },
        )
    }

    private fun beats(until: Duration): List<LiveBeat> = buildList {
        var at = 4.seconds
        while (at < until) {
            val interval = (880 + 90 * sin(at.inWholeMilliseconds / 7000.0)).toInt()
            add(LiveBeat(at, interval))
            at += interval.milliseconds
        }
    }
}
