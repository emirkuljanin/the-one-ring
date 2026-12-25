package emirkuljanin.one.ring.ui.measurements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import emirkuljanin.one.ring.ui.measurements.StepDataUiState.Status
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.measurements_asking
import emirkuljanin.one.ring.ui.resources.measurements_enable
import emirkuljanin.one.ring.ui.resources.measurements_turn_off
import emirkuljanin.one.ring.ui.resources.step_data_ask_enable
import emirkuljanin.one.ring.ui.resources.step_data_ask_turn_off
import emirkuljanin.one.ring.ui.resources.step_data_enable_detail
import emirkuljanin.one.ring.ui.resources.step_data_no_answer
import emirkuljanin.one.ring.ui.resources.step_data_not_asked
import emirkuljanin.one.ring.ui.resources.step_data_off
import emirkuljanin.one.ring.ui.resources.step_data_on
import emirkuljanin.one.ring.ui.resources.step_data_title
import emirkuljanin.one.ring.ui.resources.step_data_title_off
import emirkuljanin.one.ring.ui.resources.step_data_title_on
import emirkuljanin.one.ring.ui.resources.step_data_turn_off_detail
import emirkuljanin.one.ring.ui.text.asString
import emirkuljanin.one.ring.ui.text.joined
import emirkuljanin.one.ring.ui.text.uiText
import org.jetbrains.compose.resources.stringResource

/**
 * The Device tab's "Step data" section. The button always asks first: it changes a setting on the ring.
 *
 * @param onSwitch true to enable, false to turn off. Called only from the confirm dialog.
 */
@Composable
fun StepDataCard(state: StepDataUiState, onSwitch: (on: Boolean) -> Unit) {
    if (state !is StepDataUiState.Shown) return
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(state.status.title), style = MaterialTheme.typography.titleSmall)
            Text(
                listOfNotNull(uiText(state.status.detail), state.lastSwitch).joined(" ").asString(),
                style = MaterialTheme.typography.bodySmall,
            )
            // One call for both, so an open question survives a sync that turns the button around.
            if (state.status == Status.On || state.status == Status.Off) {
                SwitchSection(state, on = state.status == Status.Off, onSwitch)
            }
        }
    }
}

/** @param on what the button does: enable, or turn off */
@Composable
private fun SwitchSection(state: StepDataUiState.Shown, on: Boolean, onSwitch: (Boolean) -> Unit) {
    // What was asked, not only that it was: the button may turn around meanwhile.
    var asking by rememberSaveable { mutableStateOf<Boolean?>(null) }
    if (state.isSwitching) {
        WorkingRow(stringResource(Res.string.measurements_asking))
    } else {
        SecondaryButton(onClick = { asking = on }) {
            Text(stringResource(if (on) Res.string.measurements_enable else Res.string.measurements_turn_off))
        }
        state.problem?.let { ProblemText(it.asString()) }
    }
    asking?.let { asked ->
        SwitchDialog(
            on = asked,
            title = stringResource(if (asked) Res.string.step_data_ask_enable else Res.string.step_data_ask_turn_off),
            detail = stringResource(
                if (asked) Res.string.step_data_enable_detail else Res.string.step_data_turn_off_detail,
                state.ring,
            ),
            onDismiss = { asking = null },
            onConfirm = {
                asking = null
                onSwitch(asked)
            },
        )
    }
}

private val Status.title
    get() = when (this) {
        Status.NotAsked, Status.NoAnswer -> Res.string.step_data_title
        Status.On -> Res.string.step_data_title_on
        Status.Off -> Res.string.step_data_title_off
    }

private val Status.detail
    get() = when (this) {
        Status.NotAsked -> Res.string.step_data_not_asked
        Status.NoAnswer -> Res.string.step_data_no_answer
        Status.On -> Res.string.step_data_on
        Status.Off -> Res.string.step_data_off
    }
