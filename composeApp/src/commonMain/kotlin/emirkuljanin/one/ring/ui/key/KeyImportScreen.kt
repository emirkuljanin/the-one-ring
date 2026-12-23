package emirkuljanin.one.ring.ui.key

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import emirkuljanin.one.ring.core.platform.SecureScreen
import emirkuljanin.one.ring.ui.components.ProblemText
import emirkuljanin.one.ring.ui.components.WorkingRow

/** Stateful entry of Device → "Import ring key". */
@Composable
fun KeyImportScreen(viewModel: KeyImportViewModel, secureScreen: SecureScreen, onDone: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ProtectScreen(secureScreen)
    KeyImportContent(state, secureScreen.blocksScreenshots, onImport = viewModel::import, onDone = onDone)
}

@Composable
fun KeyImportContent(
    state: KeyImportUiState,
    blocksScreenshots: Boolean,
    onImport: (typedKey: String, replace: Boolean) -> Unit,
    onDone: () -> Unit,
) {
    // `remember`, not `rememberSaveable`: a key must never reach Android's saved instance state.
    var typedKey by remember { mutableStateOf("") }
    Column(
        modifier = Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Import ring key", style = MaterialTheme.typography.headlineMedium)
        when (state) {
            is KeyImportUiState.Form -> {
                Text(
                    "For a ring that already has a key: on your second phone, or after reinstalling the app. " +
                        "This changes nothing on the ring.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(
                    value = typedKey,
                    onValueChange = { typedKey = it },
                    label = { Text("Ring key") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = FontFamily.Monospace),
                    // The password type keeps the keyboard from learning or suggesting the key.
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Password,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!blocksScreenshots) ScreenshotWarning()
                state.problem?.let { ProblemText(it) }
                if (state.askReplace) {
                    ProblemText(
                        "This phone already has another key for this ring, or one it can't read. Replacing " +
                            "deletes it for good. It may be the one your ring uses, so if it can still be " +
                            "shown, back it up first.",
                    )
                    Button(onClick = { onImport(typedKey, true) }) { Text("Replace the key") }
                } else {
                    Button(onClick = { onImport(typedKey, false) }, enabled = typedKey.isNotBlank()) { Text("Import") }
                }
            }

            is KeyImportUiState.Working -> WorkingRow(state.message)

            is KeyImportUiState.Done -> {
                Text(
                    "The key for ring ${state.serialTail} is saved on this phone. Sync to check that it works.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(onClick = onDone) { Text("Done") }
            }
        }
    }
}
