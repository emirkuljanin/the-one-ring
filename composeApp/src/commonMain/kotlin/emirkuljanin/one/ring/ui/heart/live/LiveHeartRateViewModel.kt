package emirkuljanin.one.ring.ui.heart.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import emirkuljanin.one.ring.core.HeartBeat
import emirkuljanin.one.ring.core.LiveSignal
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.LiveHeartRateMeter
import emirkuljanin.one.ring.core.data.LiveResult
import emirkuljanin.one.ring.core.demo.DemoRingCore
import emirkuljanin.one.ring.core.domain.trends.LivePulse
import emirkuljanin.one.ring.core.domain.trends.livePulse
import emirkuljanin.one.ring.core.domain.trends.pulseNow
import emirkuljanin.one.ring.core.platform.BlePermissions
import emirkuljanin.one.ring.core.platform.PermissionResult
import emirkuljanin.one.ring.core.security.redactSerial
import emirkuljanin.one.ring.core.settings.RingSettings
import emirkuljanin.one.ring.ui.bluetooth.LOST_BOND
import emirkuljanin.one.ring.ui.bluetooth.NO_RING_KEY
import emirkuljanin.one.ring.ui.bluetooth.RING_BUSY
import emirkuljanin.one.ring.ui.bluetooth.connectProblem
import emirkuljanin.one.ring.ui.bluetooth.problem
import emirkuljanin.one.ring.ui.components.clockLabel
import emirkuljanin.one.ring.ui.components.whileOnScreen
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.live_no_contact
import emirkuljanin.one.ring.ui.resources.live_not_put_back
import emirkuljanin.one.ring.ui.resources.live_too_few
import emirkuljanin.one.ring.ui.resources.measurements_no_ring
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.uiText
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * Heart → "Live heart rate" (docs/product.md): the pulse beat by beat, for up to a minute, while the screen is open.
 * That is a tier 2 command, so [measureLiveHeartRate] is called only from the card's confirm dialog. Nothing is
 * stored.
 *
 * @param demoMode null until known
 * @param timeSource for the time since the start: unlike the wall clock, it never jumps
 */
@OptIn(ExperimentalTime::class)
@Suppress("LongParameterList") // one per dependency, always passed by name
class LiveHeartRateViewModel(
    private val meter: LiveHeartRateMeter,
    private val permissions: BlePermissions,
    private val demoMode: StateFlow<Boolean?>,
    settings: Flow<RingSettings>,
    private val clock: Clock,
    private val timeZone: TimeZone,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : ViewModel() {
    private sealed interface Phase {
        data class Idle(val problem: UiText? = null) : Phase

        /** @param stop completed when the user ends it. Also tells this run from an earlier one. */
        data class Running(
            val stop: CompletableDeferred<Unit>,
            val startedAt: TimeMark? = null,
            val beats: List<LiveBeat> = emptyList(),
            val pulse: Int? = null,
            val isEnding: Boolean = false,
        ) : Phase

        data class Finished(
            val pulse: LivePulse,
            val rings: List<Float?>,
            val measuredAt: String,
            val problem: UiText?,
        ) : Phase
    }

    private val phase = MutableStateFlow<Phase>(Phase.Idle())
    private var run: Job? = null
    private var leaving: Job? = null

    val state: StateFlow<LiveHeartRateUiState> = combine(demoMode, settings, phase) { isDemo, settings, phase ->
        val serial = if (isDemo == true) DemoRingCore.DEMO_SERIAL else settings.ring?.serial
        if (isDemo == null || serial == null) LiveHeartRateUiState.Hidden else phase.toUiState(redactSerial(serial))
    }
        .stateIn(viewModelScope, whileOnScreen, LiveHeartRateUiState.Hidden)

    /** The user confirmed. */
    fun measureLiveHeartRate() {
        if (phase.value is Phase.Running) return
        val stop = CompletableDeferred<Unit>()
        phase.value = Phase.Running(stop)
        run = viewModelScope.launch {
            val permission = if (demoMode.value == true) PermissionResult.Granted else permissions.ensureGranted()
            val result = when (permission) {
                PermissionResult.Granted -> meter.measure(stop::await) { onSignal(it, stop) }
                else -> null
            }
            whileRunning(stop) { it.after(result, permission) }
        }
    }

    /** Ends it early. The result so far is shown once the ring is put back. */
    fun stop() {
        val running = phase.value as? Phase.Running ?: return
        running.stop.complete(Unit)
        if (running.startedAt == null) {
            // Nothing to put back or to show, so nobody has to wait for the link.
            run?.cancel()
            phase.value = Phase.Idle()
        } else {
            whileRunning(running.stop) { it.copy(isEnding = true) }
        }
    }

    fun onShown() {
        leaving?.cancel()
    }

    /** The screen was left, or the app or the phone's screen closed. Turning the phone takes less than the delay. */
    fun onHidden() {
        leaving = viewModelScope.launch {
            delay(TURNING)
            stop()
        }
    }

    /** From a background thread. */
    private fun onSignal(signal: LiveSignal, stop: CompletableDeferred<Unit>) = whileRunning(stop) { run ->
        when (signal) {
            LiveSignal.Started -> run.copy(startedAt = timeSource.markNow())
            is LiveSignal.Beat -> run.startedAt?.let { run.with(signal.beat, it) } ?: run
        }
    }

    private fun whileRunning(stop: CompletableDeferred<Unit>, change: (Phase.Running) -> Phase) =
        phase.update { if (it is Phase.Running && it.stop === stop) change(it) else it }

    private fun Phase.Running.with(beat: HeartBeat, startedAt: TimeMark): Phase.Running {
        val beats = beats + LiveBeat(startedAt.elapsedNow(), beat.intervalMs)
        return copy(beats = beats, pulse = beats.sinceLastGap().heartBeats().pulseNow())
    }

    private fun Phase.Running.after(result: LiveResult?, permission: PermissionResult): Phase {
        val problem = if (result == null) permission.problem() else result.problem(wasStarted = startedAt != null)
        val pulse = beats.heartBeats().livePulse()
        return when {
            pulse != null ->
                Phase.Finished(pulse, beats.toRings(), clockLabel(clock.now().epochSeconds, timeZone), problem)

            problem == null && !isEnding -> Phase.Idle(uiText(Res.string.live_too_few))

            else -> Phase.Idle(problem)
        }
    }

    private fun Phase.toUiState(ring: String): LiveHeartRateUiState = when (this) {
        is Phase.Idle -> LiveHeartRateUiState.Ready(ring, problem)

        is Phase.Running -> if (startedAt == null) {
            LiveHeartRateUiState.Connecting
        } else {
            LiveHeartRateUiState.Measuring(startedAt, beats, pulse, isEnding)
        }

        is Phase.Finished -> LiveHeartRateUiState.Result(ring, pulse, rings, measuredAt, problem)
    }

    private companion object {
        val TURNING = 1.seconds
    }
}

/** Fixed texts: a core message can contain the serial. */
private fun LiveResult.problem(wasStarted: Boolean): UiText? = when (this) {
    is LiveResult.Done -> uiText(Res.string.live_not_put_back).takeUnless { putBack }
    is LiveResult.Failed -> if (wasStarted) uiText(Res.string.live_not_put_back) else error.problem()
    LiveResult.NoKey -> NO_RING_KEY
    LiveResult.Busy -> RING_BUSY
    LiveResult.NotAvailable -> uiText(Res.string.measurements_no_ring)
}

/** The usual advice is to use the charger, where the ring can't find a pulse. */
private fun RingError.problem(): UiText {
    val kind = (this as? RingError.Transport)?.kind
    val isOutOfReach = this is RingError.Interrupted || this is RingError.Failed ||
        kind == RingError.Transport.Kind.NotFound || kind == RingError.Transport.Kind.Timeout
    return if (isOutOfReach) uiText(Res.string.live_no_contact) else connectProblem(this, refusedBond = LOST_BOND)
}
