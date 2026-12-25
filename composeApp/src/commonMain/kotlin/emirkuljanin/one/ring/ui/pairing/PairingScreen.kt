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
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.cancel
import emirkuljanin.one.ring.ui.resources.device_pair
import emirkuljanin.one.ring.ui.resources.key_replace
import emirkuljanin.one.ring.ui.resources.later
import emirkuljanin.one.ring.ui.resources.pairing_back_up_now
import emirkuljanin.one.ring.ui.resources.pairing_checklist
import emirkuljanin.one.ring.ui.resources.pairing_confirm_again
import emirkuljanin.one.ring.ui.resources.pairing_confirm_detail
import emirkuljanin.one.ring.ui.resources.pairing_confirm_new
import emirkuljanin.one.ring.ui.resources.pairing_confirm_replace
import emirkuljanin.one.ring.ui.resources.pairing_demo
import emirkuljanin.one.ring.ui.resources.pairing_done
import emirkuljanin.one.ring.ui.resources.pairing_find
import emirkuljanin.one.ring.ui.resources.pairing_import
import emirkuljanin.one.ring.ui.resources.pairing_install
import emirkuljanin.one.ring.ui.resources.pairing_key_not_checked
import emirkuljanin.one.ring.ui.resources.pairing_maybe_accepted
import emirkuljanin.one.ring.ui.resources.pairing_other_phone
import emirkuljanin.one.ring.ui.resources.pairing_pair_a_ring
import emirkuljanin.one.ring.ui.resources.pairing_replace_install
import emirkuljanin.one.ring.ui.resources.pairing_replace_warning
import emirkuljanin.one.ring.ui.resources.pairing_try_sync
import emirkuljanin.one.ring.ui.resources.pairing_turn_off_demo
import emirkuljanin.one.ring.ui.resources.pairing_two_phones
import emirkuljanin.one.ring.ui.resources.pairing_unreadable_import
import emirkuljanin.one.ring.ui.resources.pairing_unreadable_replace
import emirkuljanin.one.ring.ui.resources.pairing_unreadable_title
import emirkuljanin.one.ring.ui.resources.sync_now
import emirkuljanin.one.ring.ui.resources.try_again
import emirkuljanin.one.ring.ui.shell.clearOfTabBar
import emirkuljanin.one.ring.ui.text.asString
import org.jetbrains.compose.resources.stringResource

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
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).clearOfTabBar().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(Res.string.device_pair), style = MaterialTheme.typography.headlineMedium)
        when (state) {
            PairingUiState.Starting -> Unit

            is PairingUiState.DemoData -> {
                BodyText(stringResource(Res.string.pairing_demo))
                state.problem?.let { ProblemText(it.asString()) }
                Button(onClick = actions.onTurnOffDemo) { Text(stringResource(Res.string.pairing_turn_off_demo)) }
            }

            is PairingUiState.Checklist -> ChecklistStep(state, actions)

            is PairingUiState.Working -> WorkingRow(state.message.asString())

            is PairingUiState.KeyUnreadable -> KeyUnreadableStep(state, actions)

            is PairingUiState.Confirm -> ConfirmStep(state, actions)

            is PairingUiState.Failed -> {
                ProblemText(state.message.asString())
                if (state.canTrySync) {
                    BodyText(stringResource(Res.string.pairing_maybe_accepted))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = actions.onRetry) { Text(stringResource(Res.string.try_again)) }
                    if (state.canTrySync) {
                        SecondaryButton(onClick = actions.onSyncNow) {
                            Text(stringResource(Res.string.pairing_try_sync))
                        }
                    }
                }
            }

            PairingUiState.BackUpKey -> {
                BodyText(stringResource(Res.string.pairing_back_up_now))
                keyCard()
            }

            is PairingUiState.KeyNotShown -> KeyNotShownStep(state, actions)

            PairingUiState.Done -> {
                BodyText(stringResource(Res.string.pairing_done))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = actions.onSyncNow) { Text(stringResource(Res.string.sync_now)) }
                    SecondaryButton(onClick = actions.onClose) { Text(stringResource(Res.string.later)) }
                }
            }
        }
    }
}

@Composable
private fun ChecklistStep(state: PairingUiState.Checklist, actions: PairingActions) {
    BodyText(stringResource(Res.string.pairing_checklist))
    PairingCheck.entries.forEach { check ->
        val on = check in state.ticked
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(value = on, role = Role.Checkbox) { actions.onTick(check, it) },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Checkbox(checked = on, onCheckedChange = null)
            Text(stringResource(check.label), style = MaterialTheme.typography.bodyLarge)
        }
    }
    BodyText(stringResource(Res.string.pairing_two_phones))
    state.problem?.let { ProblemText(it.asString()) }
    Button(onClick = actions.onFindRing, enabled = state.canContinue) { Text(stringResource(Res.string.pairing_find)) }
}

@Composable
private fun KeyUnreadableStep(state: PairingUiState.KeyUnreadable, actions: PairingActions) {
    Text(
        stringResource(Res.string.pairing_unreadable_title, state.serialTail),
        style = MaterialTheme.typography.titleMedium,
    )
    BodyText(stringResource(Res.string.pairing_unreadable_import))
    Button(onClick = actions.onImportKey) { Text(stringResource(Res.string.pairing_import)) }
    BodyText(stringResource(Res.string.pairing_unreadable_replace))
    SecondaryButton(onClick = actions.onReplaceKey) { Text(stringResource(Res.string.key_replace)) }
    SecondaryButton(onClick = actions.onClose) { Text(stringResource(Res.string.cancel)) }
}

@Composable
private fun ConfirmStep(state: PairingUiState.Confirm, actions: PairingActions) {
    val replaces = state.storedKey == StoredKey.Unreadable
    Text(
        stringResource(
            when (state.storedKey) {
                StoredKey.None -> Res.string.pairing_confirm_new
                StoredKey.Present -> Res.string.pairing_confirm_again
                StoredKey.Unreadable -> Res.string.pairing_confirm_replace
            },
            state.serialTail,
        ),
        style = MaterialTheme.typography.titleMedium,
    )
    if (replaces) {
        ProblemText(stringResource(Res.string.pairing_replace_warning))
    }
    BodyText(stringResource(Res.string.pairing_confirm_detail))
    Button(onClick = actions.onInstallKey) {
        Text(stringResource(if (replaces) Res.string.pairing_replace_install else Res.string.pairing_install))
    }
    if (!replaces) {
        BodyText(stringResource(Res.string.pairing_other_phone))
        SecondaryButton(onClick = actions.onImportKey) { Text(stringResource(Res.string.pairing_import)) }
    }
    SecondaryButton(onClick = actions.onClose) { Text(stringResource(Res.string.cancel)) }
}

@Composable
private fun KeyNotShownStep(state: PairingUiState.KeyNotShown, actions: PairingActions) {
    if (state.canRetry) BodyText(stringResource(Res.string.pairing_key_not_checked))
    ProblemText(state.problem.asString())
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.canRetry) {
            Button(onClick = actions.onRetry) { Text(stringResource(Res.string.try_again)) }
            SecondaryButton(onClick = actions.onClose) { Text(stringResource(Res.string.later)) }
        } else {
            Button(onClick = actions.onImportKey) { Text(stringResource(Res.string.pairing_import)) }
            SecondaryButton(onClick = actions.onRetry) { Text(stringResource(Res.string.pairing_pair_a_ring)) }
        }
    }
}

@Composable
private fun BodyText(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium)
