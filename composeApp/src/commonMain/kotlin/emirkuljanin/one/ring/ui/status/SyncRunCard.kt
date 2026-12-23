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
import emirkuljanin.one.ring.ui.resources.run_none
import emirkuljanin.one.ring.ui.resources.run_title
import emirkuljanin.one.ring.ui.text.asString
import org.jetbrains.compose.resources.stringResource

/** Diagnostics → "Last sync run": when a sync last ran, who asked for it, and how it ended. */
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
                    Text(state.outcome.asString(), style = MaterialTheme.typography.bodyMedium)
                    Text(state.title.asString(), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
