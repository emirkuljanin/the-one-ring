package emirkuljanin.one.ring.ui.heart.live

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import emirkuljanin.one.ring.ui.components.ChartCard
import emirkuljanin.one.ring.ui.components.DialogText
import emirkuljanin.one.ring.ui.components.ProblemText
import emirkuljanin.one.ring.ui.components.SecondaryButton
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.cancel
import emirkuljanin.one.ring.ui.resources.live_again
import emirkuljanin.one.ring.ui.resources.live_ask
import emirkuljanin.one.ring.ui.resources.live_ask_confirm
import emirkuljanin.one.ring.ui.resources.live_ask_detail
import emirkuljanin.one.ring.ui.resources.live_average
import emirkuljanin.one.ring.ui.resources.live_connecting
import emirkuljanin.one.ring.ui.resources.live_ending
import emirkuljanin.one.ring.ui.resources.live_measure
import emirkuljanin.one.ring.ui.resources.live_measured_at
import emirkuljanin.one.ring.ui.resources.live_pulse_description
import emirkuljanin.one.ring.ui.resources.live_range
import emirkuljanin.one.ring.ui.resources.live_result_description
import emirkuljanin.one.ring.ui.resources.live_searching
import emirkuljanin.one.ring.ui.resources.live_seconds_left
import emirkuljanin.one.ring.ui.resources.live_stop
import emirkuljanin.one.ring.ui.resources.live_subtitle
import emirkuljanin.one.ring.ui.resources.live_unit
import emirkuljanin.one.ring.ui.text.asString
import emirkuljanin.one.ring.ui.theme.prefersNoMotion
import org.jetbrains.compose.resources.stringResource

private const val SETTLE_MS = 1600

/** Stateful entry. Leaving the screen ends the measurement. */
@Composable
fun LiveHeartRateCard(viewModel: LiveHeartRateViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) {
        viewModel.onShown()
        onStopOrDispose { viewModel.onHidden() }
    }
    LiveHeartRateCard(state, onMeasure = viewModel::measureLiveHeartRate, onStop = viewModel::stop)
}

/** @param onMeasure called only from the confirm dialog: it changes a setting on the ring */
@Composable
fun LiveHeartRateCard(state: LiveHeartRateUiState, onMeasure: () -> Unit, onStop: () -> Unit) {
    when (state) {
        LiveHeartRateUiState.Hidden -> Unit
        is LiveHeartRateUiState.Ready -> ReadyCard(state, onMeasure)
        LiveHeartRateUiState.Connecting -> ConnectingCard(onStop)
        is LiveHeartRateUiState.Measuring -> MeasuringCard(state, onStop)
        is LiveHeartRateUiState.Result -> ResultCard(state, onMeasure)
    }
}

@Composable
private fun ReadyCard(state: LiveHeartRateUiState.Ready, onMeasure: () -> Unit) = ChartCard {
    Title()
    Text(
        stringResource(Res.string.live_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    state.problem?.let { ProblemText(it.asString()) }
    MeasureButton(stringResource(Res.string.live_measure), state.ring, onMeasure)
}

@Composable
private fun ConnectingCard(onStop: () -> Unit) = ChartCard {
    Title()
    RipplePicture(NO_PULSE, stringResource(Res.string.live_unit), description = null, Ripples.None)
    Status(stringResource(Res.string.live_connecting))
    StopButton(isEnabled = true, onStop)
}

@Composable
private fun MeasuringCard(state: LiveHeartRateUiState.Measuring, onStop: () -> Unit) = ChartCard {
    val isStill = prefersNoMotion()
    val elapsed = elapsedSince(state.startedAt, everyFrame = !isStill)
    val left by remember(state.startedAt) { derivedStateOf { secondsLeft(elapsed.value) } }
    val isEnding = state.isEnding || left == 0
    val isLost by remember(state.beats) { derivedStateOf { state.beats.isPulseLost(elapsed.value) } }
    val pulse = state.pulse.takeUnless { isLost && !isEnding }
    Title(if (isEnding) null else stringResource(Res.string.live_seconds_left, left))
    RipplePicture(
        pulse?.toString() ?: NO_PULSE,
        stringResource(Res.string.live_unit),
        pulse?.let { stringResource(Res.string.live_pulse_description, it) },
        if (isStill) Ripples.None else Ripples.Moving(state.beats) { elapsed.value },
    )
    Status(
        when {
            isEnding -> stringResource(Res.string.live_ending)
            pulse == null -> stringResource(Res.string.live_searching)
            else -> ""
        },
    )
    StopButton(isEnabled = !isEnding, onStop)
}

@Composable
private fun ResultCard(state: LiveHeartRateUiState.Result, onMeasure: () -> Unit) = ChartCard {
    val isStill = prefersNoMotion()
    val progress = remember(state.rings) { Animatable(if (isStill) 1f else 0f) }
    LaunchedEffect(progress) { progress.animateTo(1f, tween(SETTLE_MS, easing = EaseOutCubic)) }
    Title(stringResource(Res.string.live_measured_at, state.measuredAt))
    RipplePicture(
        state.pulse.average.toString(),
        stringResource(Res.string.live_average),
        stringResource(Res.string.live_result_description, state.pulse.average),
        Ripples.Settled(state.rings) { progress.value },
    )
    Status(stringResource(Res.string.live_range, state.pulse.lowest, state.pulse.highest))
    state.problem?.let { ProblemText(it.asString()) }
    MeasureButton(
        stringResource(Res.string.live_again),
        state.ring,
        onMeasure,
        Modifier.align(Alignment.CenterHorizontally),
    )
}

/** Shown for as long as it runs. That also keeps the phone awake: a dark screen would end the measurement. */
@Composable
private fun ColumnScope.StopButton(isEnabled: Boolean, onStop: () -> Unit) =
    SecondaryButton(onStop, Modifier.align(Alignment.CenterHorizontally).keepScreenOn(), enabled = isEnabled) {
        Text(stringResource(Res.string.live_stop))
    }

@Composable
private fun MeasureButton(label: String, ring: String, onMeasure: () -> Unit, modifier: Modifier = Modifier) {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    Button(onClick = { isAsking = true }, modifier) { Text(label) }
    if (!isAsking) return
    AlertDialog(
        onDismissRequest = { isAsking = false },
        title = { Text(stringResource(Res.string.live_ask)) },
        text = { DialogText(stringResource(Res.string.live_ask_detail, ring)) },
        confirmButton = {
            TextButton(
                onClick = {
                    isAsking = false
                    onMeasure()
                },
            ) { Text(stringResource(Res.string.live_ask_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = { isAsking = false }) { Text(stringResource(Res.string.cancel)) }
        },
    )
}

private const val NO_PULSE = "–"
