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

/** Diagnostics → "Last sync run": when a sync last ran, who asked for it, and how it ended. */
@Composable
fun SyncRunCard(state: SyncRunUiState) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Last sync run", style = MaterialTheme.typography.titleSmall)
            when (state) {
                SyncRunUiState.Loading -> Text("…", style = MaterialTheme.typography.bodyMedium)

                SyncRunUiState.Empty -> Text("No sync has run yet", style = MaterialTheme.typography.bodyMedium)

                is SyncRunUiState.Content -> {
                    Text(state.outcome, style = MaterialTheme.typography.bodyMedium)
                    Text(state.title, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
