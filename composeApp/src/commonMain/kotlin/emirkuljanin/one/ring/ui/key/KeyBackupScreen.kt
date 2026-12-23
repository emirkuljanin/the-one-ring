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

/** Stateful entry of Device → "Back up ring key". */
@Composable
fun KeyBackupScreen(
    viewModel: KeyBackupViewModel,
    ticket: KeyBackupTicket,
    secureScreen: SecureScreen,
    onDone: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Switching tabs keeps the ViewModel, so onCleared wouldn't be enough. A rotation asks again too.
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
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Back up ring key", style = MaterialTheme.typography.headlineMedium)
        when (state) {
            is KeyBackupUiState.Ask -> {
                Text(
                    "The key opens your ring's data. Show it only when nobody can see your screen.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                state.problem?.let { ProblemText(it) }
                Button(onClick = onShow, enabled = !state.isLoading) { Text("Show the key") }
            }

            KeyBackupUiState.Showing -> keyCard()

            KeyBackupUiState.Saved -> {
                Text("The key is hidden again.", style = MaterialTheme.typography.bodyMedium)
                Button(onClick = onDone) { Text("Done") }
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
    var copyNotice by remember { mutableStateOf<String?>(null) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Your ring's key", style = MaterialTheme.typography.titleMedium)
            Text(
                "Save it in your password manager now. It's the only way back to your ring if this app " +
                    "is removed: the official app can't reset a ring that uses this key. Keep any older copy " +
                    "of the key until a sync has worked.",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!secureScreen.blocksScreenshots) ScreenshotWarning()
            Text(
                // Groups of four are easier to check by eye. Copy and import use the plain key.
                readKey()?.let(::grouped) ?: "The key is hidden",
                style = MaterialTheme.typography.titleLarge,
                fontFamily = FontFamily.Monospace,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryButton(onClick = {
                    val copied = readKey()?.let(secureScreen::copySecret) == true
                    copyNotice =
                        if (copied) "Copied: paste it into your password manager" else "Couldn't copy: type it over"
                }) { Text("Copy") }
                Button(
                    onClick = {
                        secureScreen.clearCopiedSecret()
                        onSaved()
                    },
                    enabled = readKey() != null,
                ) { Text("I've saved it") }
            }
            copyNotice?.let {
                Text(
                    it,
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
    DisposableEffect(secureScreen) {
        secureScreen.protect()
        onDispose { secureScreen.release() }
    }
}

/** For iPhones, which can't block screenshots. */
@Composable
internal fun ScreenshotWarning() {
    Text(
        "Don't take a screenshot here: it would put the key in your photos.",
        style = MaterialTheme.typography.bodyMedium,
    )
}

/** Two lines of four groups. */
private fun grouped(key: String): String =
    key.chunked(GROUP).chunked(GROUPS_PER_LINE).joinToString("\n") { it.joinToString(" ") }

private const val GROUP = 4
private const val GROUPS_PER_LINE = 4
