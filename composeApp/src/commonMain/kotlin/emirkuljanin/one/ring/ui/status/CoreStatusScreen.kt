package emirkuljanin.one.ring.ui.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.app_name
import emirkuljanin.one.ring.ui.resources.core_reachable
import emirkuljanin.one.ring.ui.resources.core_unreachable
import emirkuljanin.one.ring.ui.resources.retry
import emirkuljanin.one.ring.ui.shell.clearOfTabBar
import org.jetbrains.compose.resources.stringResource

/** Stateful entry: collects the ViewModel's state and forwards events. */
@Composable
fun CoreStatusScreen(
    viewModel: CoreStatusViewModel,
    syncRun: SyncRunViewModel,
    connectionTest: ConnectionTestViewModel,
    asleepSignal: AsleepSignalViewModel,
    backgroundWake: BackgroundWakeViewModel,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val run by syncRun.state.collectAsStateWithLifecycle()
    val test by connectionTest.state.collectAsStateWithLifecycle()
    val signal by asleepSignal.state.collectAsStateWithLifecycle()
    val wake by backgroundWake.state.collectAsStateWithLifecycle()
    CoreStatusContent(state = state, onRetry = viewModel::refresh) {
        SyncRunCard(run)
        BackgroundWakeCard(wake)
        ConnectionTestCard(test, onRun = connectionTest::run)
        AsleepSignalCard(signal)
    }
}

/** Stateless content: easy to preview and to test, because it only takes plain values. */
@Composable
fun CoreStatusContent(
    state: CoreStatusUiState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    extra: @Composable () -> Unit = {},
) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .clearOfTabBar()
                .safeContentPadding()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(Res.string.app_name), style = MaterialTheme.typography.headlineMedium)
            when (state) {
                CoreStatusUiState.Loading -> CircularProgressIndicator()

                is CoreStatusUiState.Content -> {
                    Text(state.coreVersion, style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(Res.string.core_reachable, state.platform),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                is CoreStatusUiState.Error -> {
                    Text(
                        stringResource(Res.string.core_unreachable, state.message),
                        color = MaterialTheme.colorScheme.error,
                    )
                    Button(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
                }
            }
            extra()
        }
    }
}
