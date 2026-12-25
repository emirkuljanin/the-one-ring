package emirkuljanin.one.ring.ui.key

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import emirkuljanin.one.ring.core.platform.SecureScreen
import emirkuljanin.one.ring.core.security.KeyBackupTicket
import emirkuljanin.one.ring.ui.components.ProblemText
import emirkuljanin.one.ring.ui.components.SecondaryButton
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.done
import emirkuljanin.one.ring.ui.resources.key_backup_ask
import emirkuljanin.one.ring.ui.resources.key_backup_title
import emirkuljanin.one.ring.ui.resources.key_card_detail
import emirkuljanin.one.ring.ui.resources.key_card_title
import emirkuljanin.one.ring.ui.resources.key_copied
import emirkuljanin.one.ring.ui.resources.key_copy
import emirkuljanin.one.ring.ui.resources.key_hidden
import emirkuljanin.one.ring.ui.resources.key_hidden_again
import emirkuljanin.one.ring.ui.resources.key_no_screenshot
import emirkuljanin.one.ring.ui.resources.key_not_copied
import emirkuljanin.one.ring.ui.resources.key_saved
import emirkuljanin.one.ring.ui.resources.key_screen_covered
import emirkuljanin.one.ring.ui.resources.key_show
import emirkuljanin.one.ring.ui.shell.clearOfTabBar
import emirkuljanin.one.ring.ui.text.asString
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Stateful entry of Device → "Back up ring key". */
@Composable
fun KeyBackupScreen(
    viewModel: KeyBackupViewModel,
    ticket: KeyBackupTicket,
    secureScreen: SecureScreen,
    onDone: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Switching tabs keeps the ViewModel, so onCleared wouldn't be enough. On Android, turning the phone asks again
    // too; an iPhone keeps showing it.
    DisposableEffect(viewModel) { onDispose(viewModel::hide) }
    KeyBackupContent(state, onShow = viewModel::show, onDone = onDone) {
        KeyBackupCard(ticket::peek, secureScreen, onSaved = viewModel::saved)
    }
}

/** [keyCard] draws the key itself, so this composable and its previews never see it. */
@Composable
fun KeyBackupContent(
    state: KeyBackupUiState,
    onShow: () -> Unit,
    onDone: () -> Unit,
    keyCard: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).clearOfTabBar().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(Res.string.key_backup_title), style = MaterialTheme.typography.headlineMedium)
        when (state) {
            is KeyBackupUiState.Ask -> {
                Text(
                    stringResource(Res.string.key_backup_ask),
                    style = MaterialTheme.typography.bodyMedium,
                )
                state.problem?.let { ProblemText(it.asString()) }
                Button(onClick = onShow, enabled = !state.isLoading) { Text(stringResource(Res.string.key_show)) }
            }

            KeyBackupUiState.Showing -> keyCard()

            KeyBackupUiState.Saved -> {
                Text(stringResource(Res.string.key_hidden_again), style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onDone) { Text(stringResource(Res.string.done)) }
            }
        }
    }
}

/**
 * The only place the auth key is drawn (ring-safety skill). [readKey] is called while drawing, so
 * the key is in no state holder. The screen is protected for as long as this card is shown.
 */
@Composable
fun KeyBackupCard(readKey: () -> String?, secureScreen: SecureScreen, onSaved: () -> Unit) {
    ProtectScreen(secureScreen)
    var copyNotice by remember { mutableStateOf<StringResource?>(null) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(Res.string.key_card_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(Res.string.key_card_detail),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!secureScreen.blocksScreenshots) ScreenshotWarning()
            Text(
                // Groups of four are easier to check by eye. Copy and import use the plain key.
                readKey()?.let(::grouped) ?: stringResource(Res.string.key_hidden),
                style = MaterialTheme.typography.titleLarge,
                fontFamily = FontFamily.Monospace,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryButton(onClick = {
                    val copied = readKey()?.let(secureScreen::copySecret) == true
                    copyNotice = if (copied) Res.string.key_copied else Res.string.key_not_copied
                }) { Text(stringResource(Res.string.key_copy)) }
                Button(
                    onClick = {
                        secureScreen.clearCopiedSecret()
                        onSaved()
                    },
                    enabled = readKey() != null,
                ) { Text(stringResource(Res.string.key_saved)) }
            }
            copyNotice?.let {
                Text(
                    stringResource(it),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

/**
 * Keeps recordings and the app switcher from seeing this part of the UI, and screenshots where the
 * platform can ([SecureScreen.blocksScreenshots]; elsewhere, show a [ScreenshotWarning]).
 */
@Composable
internal fun ProtectScreen(secureScreen: SecureScreen) {
    val coverText = stringResource(Res.string.key_screen_covered)
    DisposableEffect(secureScreen, coverText) {
        secureScreen.protect(coverText)
        onDispose { secureScreen.release() }
    }
}

/** For iPhones, which can't block screenshots. */
@Composable
internal fun ScreenshotWarning() {
    Text(
        stringResource(Res.string.key_no_screenshot),
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** Two lines of four groups. */
private fun grouped(key: String): String =
    key.chunked(GROUP).chunked(GROUPS_PER_LINE).joinToString("\n") { it.joinToString(" ") }

private const val GROUP = 4
private const val GROUPS_PER_LINE = 4
