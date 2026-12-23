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
import emirkuljanin.one.ring.ui.components.ProblemText
import emirkuljanin.one.ring.ui.components.SecondaryButton
import emirkuljanin.one.ring.ui.components.WorkingRow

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
            Text(state.status.title(), style = MaterialTheme.typography.titleSmall)
            Text(state.status.detail(), style = MaterialTheme.typography.bodySmall)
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
        WorkingRow("Asking the ring…")
    } else {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (status.off != null) SecondaryButton(onClick = { asking = true }) { Text(ENABLE) }
            if (status.on != null) SecondaryButton(onClick = { asking = false }) { Text(TURN_OFF) }
        }
        state.problem?.let { ProblemText(it) }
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
    val changes = "This changes a setting on ring $ring: it will"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (on) "Enable measurements?" else "Turn off measurements?") },
        text = {
            Text(
                if (on) {
                    "$changes measure daytime heart rate and SpO2 by itself, which uses more of its battery. " +
                        "You can turn them off again here."
                } else {
                    "$changes stop measuring daytime heart rate and SpO2 by itself. What is already on this phone " +
                        "stays, and you can enable them again here."
                },
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(if (on) ENABLE else TURN_OFF) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private const val ENABLE = "Enable"
private const val TURN_OFF = "Turn off"

private fun MeasurementsUiState.Status.title(): String = when (this) {
    MeasurementsUiState.Status.NotAsked, MeasurementsUiState.Status.NoAnswer -> "Measurements"

    is MeasurementsUiState.Status.Known -> when {
        off == null -> "Measurements on"
        on == null -> "Measurements off"
        else -> "Measurements partly on"
    }
}

private fun MeasurementsUiState.Status.detail(): String = when (this) {
    MeasurementsUiState.Status.NotAsked -> "Sync to see whether your ring measures daytime heart rate and SpO2"

    MeasurementsUiState.Status.NoAnswer ->
        "Your ring didn't say whether it measures daytime heart rate and SpO2. Put it on its charger and sync again."

    is MeasurementsUiState.Status.Known -> listOfNotNull(
        on?.let { "Your ring measures $it by itself." },
        off?.let { "Switched off on your ring: $it." },
        "A ring starts like this after a reset.".takeIf { on == null && lastSwitch == null },
        lastSwitch?.let { "$it." },
    ).joinToString(" ")
}
