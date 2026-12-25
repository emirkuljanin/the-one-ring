package emirkuljanin.one.ring.ui.measurements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.components.DialogText
import emirkuljanin.one.ring.ui.components.ProblemText
import emirkuljanin.one.ring.ui.components.SecondaryButton
import emirkuljanin.one.ring.ui.components.WorkingRow
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.cancel
import emirkuljanin.one.ring.ui.resources.measurements_ask_enable
import emirkuljanin.one.ring.ui.resources.measurements_ask_turn_off
import emirkuljanin.one.ring.ui.resources.measurements_asking
import emirkuljanin.one.ring.ui.resources.measurements_enable
import emirkuljanin.one.ring.ui.resources.measurements_enable_detail
import emirkuljanin.one.ring.ui.resources.measurements_left_live
import emirkuljanin.one.ring.ui.resources.measurements_no_answer
import emirkuljanin.one.ring.ui.resources.measurements_not_asked
import emirkuljanin.one.ring.ui.resources.measurements_off
import emirkuljanin.one.ring.ui.resources.measurements_on
import emirkuljanin.one.ring.ui.resources.measurements_reset_hint
import emirkuljanin.one.ring.ui.resources.measurements_title
import emirkuljanin.one.ring.ui.resources.measurements_title_off
import emirkuljanin.one.ring.ui.resources.measurements_title_on
import emirkuljanin.one.ring.ui.resources.measurements_title_partly
import emirkuljanin.one.ring.ui.resources.measurements_turn_off
import emirkuljanin.one.ring.ui.resources.measurements_turn_off_detail
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.asString
import emirkuljanin.one.ring.ui.text.joined
import emirkuljanin.one.ring.ui.text.uiText
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The Device tab's "Measurements" section. Both buttons always ask first: they change a setting on the ring.
 *
 * @param onSwitch true to enable, false to turn off. Called only from the confirm dialog.
 */
@Composable
fun MeasurementsCard(state: MeasurementsUiState, onSwitch: (on: Boolean) -> Unit) {
    if (state !is MeasurementsUiState.Shown) return
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(state.status.title()), style = MaterialTheme.typography.titleSmall)
            Text(state.status.detail().asString(), style = MaterialTheme.typography.bodySmall)
            if (state.status is MeasurementsUiState.Status.Known) SwitchSection(state, state.status, onSwitch)
        }
    }
}

@Composable
private fun SwitchSection(
    state: MeasurementsUiState.Shown,
    status: MeasurementsUiState.Status.Known,
    onSwitch: (Boolean) -> Unit,
) {
    var asking by rememberSaveable { mutableStateOf<Boolean?>(null) }
    if (state.isSwitching) {
        WorkingRow(stringResource(Res.string.measurements_asking))
    } else {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (status.off !=
                null
            ) {
                SecondaryButton(onClick = {
                    asking = true
                }) { Text(stringResource(Res.string.measurements_enable)) }
            }
            if (status.on !=
                null
            ) {
                SecondaryButton(onClick = {
                    asking = false
                }) { Text(stringResource(Res.string.measurements_turn_off)) }
            }
        }
        state.problem?.let { ProblemText(it.asString()) }
    }
    asking?.let { on ->
        ConfirmSwitch(on, state.ring, onDismiss = { asking = null }) {
            asking = null
            onSwitch(on)
        }
    }
}

/** Always names both: the ring may have changed since the last sync, and the command sets both. */
@Composable
private fun ConfirmSwitch(on: Boolean, ring: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (on) Res.string.measurements_ask_enable else Res.string.measurements_ask_turn_off))
        },
        text = {
            DialogText(
                stringResource(
                    if (on) Res.string.measurements_enable_detail else Res.string.measurements_turn_off_detail,
                    ring,
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(if (on) Res.string.measurements_enable else Res.string.measurements_turn_off))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } },
    )
}

private fun MeasurementsUiState.Status.title(): StringResource = when (this) {
    MeasurementsUiState.Status.NotAsked, MeasurementsUiState.Status.NoAnswer -> Res.string.measurements_title

    is MeasurementsUiState.Status.Known -> when {
        off == null -> Res.string.measurements_title_on
        on == null && showsLeftLive -> Res.string.measurements_title
        on == null -> Res.string.measurements_title_off
        else -> Res.string.measurements_title_partly
    }
}

private fun MeasurementsUiState.Status.detail(): UiText = when (this) {
    MeasurementsUiState.Status.NotAsked -> uiText(Res.string.measurements_not_asked)

    MeasurementsUiState.Status.NoAnswer -> uiText(Res.string.measurements_no_answer)

    is MeasurementsUiState.Status.Known -> listOfNotNull(
        on?.let { uiText(Res.string.measurements_on, it) },
        off?.let { uiText(Res.string.measurements_off, it) },
        uiText(Res.string.measurements_left_live).takeIf { showsLeftLive },
        uiText(Res.string.measurements_reset_hint).takeIf { showsResetHint },
        lastSwitch,
    ).joined(" ")
}
