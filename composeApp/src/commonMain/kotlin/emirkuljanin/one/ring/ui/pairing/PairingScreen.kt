package emirkuljanin.one.ring.ui.pairing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import emirkuljanin.one.ring.core.platform.SecureScreen
import emirkuljanin.one.ring.core.security.KeyBackupTicket
import emirkuljanin.one.ring.ui.key.KeyBackupCard
import emirkuljanin.one.ring.ui.key.ProblemText

/** What the pairing steps can do. */
class PairingActions(
    val onTurnOffDemo: () -> Unit = {},
    val onTick: (PairingCheck, Boolean) -> Unit = { _, _ -> },
    val onFindRing: () -> Unit = {},
    val onInstallKey: () -> Unit = {},
    val onImportKey: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onSyncNow: () -> Unit = {},
    val onClose: () -> Unit = {},
)

/** Stateful entry of Device → "Pair ring". */
@Composable
fun PairingScreen(
    viewModel: PairingViewModel,
    ticket: KeyBackupTicket,
    secureScreen: SecureScreen,
    onImportKey: () -> Unit,
    onClose: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val actions = PairingActions(
        onTurnOffDemo = viewModel::turnOffDemo,
        onTick = viewModel::tick,
        onFindRing = viewModel::findRing,
        onInstallKey = viewModel::installKey,
        onImportKey = onImportKey,
        onRetry = viewModel::retry,
        onSyncNow = {
            viewModel.syncNow()
            onClose()
        },
        onClose = onClose,
    )
    PairingContent(state, actions) { KeyBackupCard(ticket::peek, secureScreen, onSaved = viewModel::keySaved) }
}

/** [keyCard] draws the key itself, so this composable never sees it. */
@Composable
fun PairingContent(state: PairingUiState, actions: PairingActions, keyCard: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Pair ring", style = MaterialTheme.typography.headlineMedium)
        when (state) {
            PairingUiState.Starting -> Unit

            PairingUiState.DemoData -> {
                BodyText("Turn off demo data to pair: pairing needs your real ring.")
                Button(onClick = actions.onTurnOffDemo) { Text("Turn off demo data") }
            }

            is PairingUiState.Checklist -> ChecklistStep(state, actions)

            is PairingUiState.Working -> WorkingRow(state.message)

            is PairingUiState.Confirm -> ConfirmStep(state, actions)

            is PairingUiState.Failed -> {
                ProblemText(state.message)
                if (state.canTrySync) {
                    BodyText("The ring may have accepted the key already. A sync shows whether it did.")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = actions.onRetry) { Text("Try again") }
                    if (state.canTrySync) OutlinedButton(onClick = actions.onSyncNow) { Text("Try a sync") }
                }
            }

            PairingUiState.BackUpKey -> {
                BodyText("One more step: back up your ring's key. It's only on this phone until you do.")
                keyCard()
            }

            is PairingUiState.KeyNotShown -> {
                BodyText("Your ring's key still needs a backup.")
                ProblemText(state.problem)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = actions.onRetry) { Text("Try again") }
                    OutlinedButton(onClick = actions.onClose) { Text("Later") }
                }
            }

            PairingUiState.Done -> {
                BodyText("The key is backed up. Sync to check that your ring works with this phone.")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = actions.onSyncNow) { Text("Sync now") }
                    OutlinedButton(onClick = actions.onClose) { Text("Later") }
                }
            }
        }
    }
}

@Composable
private fun ChecklistStep(state: PairingUiState.Checklist, actions: PairingActions) {
    BodyText("Pairing gives your ring a new key, so only this app can use it. Tick all of these first:")
    PairingCheck.entries.forEach { check ->
        val on = check in state.ticked
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(value = on, role = Role.Checkbox) { actions.onTick(check, it) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Checkbox(checked = on, onCheckedChange = null)
            Text(check.label, style = MaterialTheme.typography.bodyLarge)
        }
    }
    state.problem?.let { ProblemText(it) }
    Button(onClick = actions.onFindRing, enabled = state.canContinue) { Text("Find my ring") }
}

@Composable
private fun ConfirmStep(state: PairingUiState.Confirm, actions: PairingActions) {
    Text(
        if (state.reusesKey) {
            "Install this phone's saved key on ring ${state.serialTail} again?"
        } else {
            "Install a new key on ring ${state.serialTail}?"
        },
        style = MaterialTheme.typography.titleMedium,
    )
    BodyText(
        "The key is saved on this phone first. After this, the official Oura app can't use the ring " +
            "unless it's factory-reset again.",
    )
    Button(onClick = actions.onInstallKey) { Text("Install the key") }
    BodyText("Already paired the ring with your other phone? Don't install a key: import that one here.")
    OutlinedButton(onClick = actions.onImportKey) { Text("Import a key") }
    OutlinedButton(onClick = actions.onClose) { Text("Cancel") }
}

@Composable
internal fun WorkingRow(message: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        Text(
            message,
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun BodyText(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium)
