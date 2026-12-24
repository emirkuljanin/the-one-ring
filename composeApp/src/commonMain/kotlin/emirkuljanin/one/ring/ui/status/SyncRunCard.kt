package emirkuljanin.one.ring.ui.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.run_background_failed
import emirkuljanin.one.ring.ui.resources.run_background_none
import emirkuljanin.one.ring.ui.resources.run_background_title
import emirkuljanin.one.ring.ui.resources.run_none
import emirkuljanin.one.ring.ui.resources.run_title
import emirkuljanin.one.ring.ui.text.asString
import org.jetbrains.compose.resources.stringResource

/** Diagnostics → "Last sync run": when a sync last ran, who asked for it and how it ended, then the background runs. */
@Composable
fun SyncRunCard(state: SyncRunUiState) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.run_title), style = MaterialTheme.typography.titleSmall)
            when (state) {
                SyncRunUiState.Loading -> Text("…", style = MaterialTheme.typography.bodyMedium)

                SyncRunUiState.Empty -> Text(
                    stringResource(Res.string.run_none),
                    style = MaterialTheme.typography.bodyMedium,
                )

                is SyncRunUiState.Content -> {
                    RunTexts(state.last)
                    BackgroundRun(stringResource(Res.string.run_background_title), state.background)
                    state.failedBackground?.let { BackgroundRun(stringResource(Res.string.run_background_failed), it) }
                }
            }
        }
    }
}

@Composable
private fun BackgroundRun(title: String, run: SyncRunUiState.Run?) {
    Text(title, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
    if (run == null) {
        Text(stringResource(Res.string.run_background_none), style = MaterialTheme.typography.bodyMedium)
    } else {
        RunTexts(run)
    }
}

@Composable
private fun RunTexts(run: SyncRunUiState.Run) {
    Text(run.outcome.asString(), style = MaterialTheme.typography.bodyMedium)
    Text(run.title.asString(), style = MaterialTheme.typography.bodySmall)
}
