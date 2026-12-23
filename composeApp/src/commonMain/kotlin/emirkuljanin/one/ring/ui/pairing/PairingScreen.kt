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
import emirkuljanin.one.ring.core.data.StoredKey
import emirkuljanin.one.ring.core.platform.SecureScreen
import emirkuljanin.one.ring.core.security.KeyBackupTicket
import emirkuljanin.one.ring.ui.components.ProblemText
import emirkuljanin.one.ring.ui.components.SecondaryButton
import emirkuljanin.one.ring.ui.components.WorkingRow
import emirkuljanin.one.ring.ui.key.KeyBackupCard

/** What the pairing steps can do. */
class PairingActions(
    val onTurnOffDemo: () -> Unit = {},
    val onTick: (PairingCheck, Boolean) -> Unit = { _, _ -> },
    val onFindRing: () -> Unit = {},
    val onInstallKey: () -> Unit = {},
    val onImportKey: () -> Unit = {},
    val onReplaceKey: () -> Unit = {},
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
        onReplaceKey = viewModel::replaceKey,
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

            is PairingUiState.DemoData -> {
                BodyText("Turn off demo data to pair: pairing needs your real ring.")
                state.problem?.let { ProblemText(it) }
                Button(onClick = actions.onTurnOffDemo) { Text("Turn off demo data") }
            }

            is PairingUiState.Checklist -> ChecklistStep(state, actions)

            is PairingUiState.Working -> WorkingRow(state.message)

            is PairingUiState.KeyUnreadable -> KeyUnreadableStep(state, actions)

            is PairingUiState.Confirm -> ConfirmStep(state, actions)

            is PairingUiState.Failed -> {
                ProblemText(state.message)
                if (state.canTrySync) {
                    BodyText("The ring may have accepted the key already. A sync shows whether it did.")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = actions.onRetry) { Text("Try again") }
                    if (state.canTrySync) SecondaryButton(onClick = actions.onSyncNow) { Text("Try a sync") }
                }
            }

            PairingUiState.BackUpKey -> {
                BodyText("One more step: back up your ring's key. It's only on this phone until you do.")
                keyCard()
            }

            is PairingUiState.KeyNotShown -> KeyNotShownStep(state, actions)

            PairingUiState.Done -> {
                BodyText("The key is backed up. Sync to check that your ring works with this phone.")
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = actions.onSyncNow) { Text("Sync now") }
                    SecondaryButton(onClick = actions.onClose) { Text("Later") }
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
private fun KeyUnreadableStep(state: PairingUiState.KeyUnreadable, actions: PairingActions) {
    Text(
        "This phone can't read its key for ring ${state.serialTail} any more",
        style = MaterialTheme.typography.titleMedium,
    )
    BodyText(
        "If you saved the key, or your other phone still has it, import it here. If the ring was just " +
            "factory-reset, open Pair ring again after that: it puts the key back on the ring.",
    )
    Button(onClick = actions.onImportKey) { Text("Import a key") }
    BodyText(
        "No copy left? Then replace it with a new key. The ring only accepts one after a factory reset, and the " +
            "official app can't reset a ring that uses this app's key.",
    )
    SecondaryButton(onClick = actions.onReplaceKey) { Text("Replace the key") }
    SecondaryButton(onClick = actions.onClose) { Text("Cancel") }
}

@Composable
private fun ConfirmStep(state: PairingUiState.Confirm, actions: PairingActions) {
    val replaces = state.storedKey == StoredKey.Unreadable
    Text(
        when (state.storedKey) {
            StoredKey.None -> "Install a new key on ring ${state.serialTail}?"
            StoredKey.Present -> "Install this phone's saved key on ring ${state.serialTail} again?"
            StoredKey.Unreadable -> "Replace the key for ring ${state.serialTail} with a new one?"
        },
        style = MaterialTheme.typography.titleMedium,
    )
    if (replaces) {
        ProblemText(
            "This deletes the old key from this phone for good. Once the ring has the new key, every copy of the " +
                "old one stops working, also on your other phone.",
        )
    }
    BodyText(
        "The key is saved on this phone first. After this, the official Oura app can't use the ring " +
            "unless it's factory-reset again.",
    )
    Button(onClick = actions.onInstallKey) { Text(if (replaces) "Replace and install" else "Install the key") }
    if (!replaces) {
        BodyText("Already paired the ring with your other phone? Don't install a key: import that one here.")
        SecondaryButton(onClick = actions.onImportKey) { Text("Import a key") }
    }
    SecondaryButton(onClick = actions.onClose) { Text("Cancel") }
}

@Composable
private fun KeyNotShownStep(state: PairingUiState.KeyNotShown, actions: PairingActions) {
    if (state.canRetry) BodyText("The app couldn't check your ring's key.")
    ProblemText(state.problem)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.canRetry) {
            Button(onClick = actions.onRetry) { Text("Try again") }
            SecondaryButton(onClick = actions.onClose) { Text("Later") }
        } else {
            Button(onClick = actions.onImportKey) { Text("Import a key") }
            SecondaryButton(onClick = actions.onRetry) { Text("Pair a ring") }
        }
    }
}

@Composable
private fun BodyText(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium)
