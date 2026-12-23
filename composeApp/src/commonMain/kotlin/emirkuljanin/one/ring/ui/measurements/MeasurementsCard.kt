package emirkuljanin.one.ring.ui.measurements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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

/** The Device tab's "Measurements" section. "Enable" always asks first: it changes a setting on the ring. */
@Composable
fun MeasurementsCard(state: MeasurementsUiState, onEnable: () -> Unit) {
    if (state !is MeasurementsUiState.Shown) return
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(state.status.title(), style = MaterialTheme.typography.titleSmall)
            Text(state.status.detail(), style = MaterialTheme.typography.bodySmall)
            if (state.status is MeasurementsUiState.Status.Off) {
                EnableSection(state, state.status.what, onEnable)
            }
        }
    }
}

@Composable
private fun EnableSection(state: MeasurementsUiState.Shown, what: String, onEnable: () -> Unit) {
    var isAsking by rememberSaveable { mutableStateOf(false) }
    if (state.isEnabling) {
        WorkingRow("Asking the ring…")
    } else {
        SecondaryButton(onClick = { isAsking = true }) {
            Text(if (state.problem == null) "Enable" else "Try again")
        }
        state.problem?.let { ProblemText(it) }
    }
    if (isAsking) {
        AlertDialog(
            onDismissRequest = { isAsking = false },
            title = { Text("Enable measurements?") },
            text = {
                Text(
                    "This changes a setting on ring ${state.ring}: it will measure $what by itself, which uses " +
                        "more of its battery. This app can't switch it off again.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        isAsking = false
                        onEnable()
                    },
                ) { Text("Enable") }
            },
            dismissButton = { TextButton(onClick = { isAsking = false }) { Text("Cancel") } },
        )
    }
}

private fun MeasurementsUiState.Status.title(): String = when (this) {
    MeasurementsUiState.Status.Unknown -> "Measurements"
    is MeasurementsUiState.Status.Off -> "Measurements off"
    is MeasurementsUiState.Status.On -> "Measurements on"
}

private fun MeasurementsUiState.Status.detail(): String = when (this) {
    MeasurementsUiState.Status.Unknown -> "Sync to see whether your ring measures daytime heart rate and SpO2"

    is MeasurementsUiState.Status.Off ->
        "Switched off on your ring: $what. That's normal after pairing it here."

    is MeasurementsUiState.Status.On ->
        "Your ring measures daytime heart rate and SpO2 by itself" +
            when {
                enabledOn != null -> ". Enabled from this phone on $enabledOn."
                triedOn != null -> ". Last tried to enable from this phone on $triedOn."
                else -> ""
            }
}
