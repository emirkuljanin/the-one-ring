package emirkuljanin.one.ring.ui.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** Stateful entry: collects the ViewModel's state and forwards events. */
@Composable
fun CoreStatusScreen(viewModel: CoreStatusViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CoreStatusContent(state = state, onRetry = viewModel::refresh)
}

/** Stateless content: easy to preview and to test, because it only takes plain values. */
@Composable
fun CoreStatusContent(state: CoreStatusUiState, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.safeContentPadding().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("The One Ring", style = MaterialTheme.typography.headlineMedium)
            when (state) {
                CoreStatusUiState.Loading -> CircularProgressIndicator()

                is CoreStatusUiState.Content -> {
                    Text(state.coreVersion, style = MaterialTheme.typography.titleMedium)
                    Text("Rust core reachable on ${state.platform}", style = MaterialTheme.typography.bodyMedium)
                }

                is CoreStatusUiState.Error -> {
                    Text("Rust core unreachable: ${state.message}", color = MaterialTheme.colorScheme.error)
                    Button(onClick = onRetry) { Text("Retry") }
                }
            }
        }
    }
}
