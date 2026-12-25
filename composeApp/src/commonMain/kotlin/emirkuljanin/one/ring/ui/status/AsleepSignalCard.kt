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
import emirkuljanin.one.ring.ui.resources.signal_hint
import emirkuljanin.one.ring.ui.resources.signal_none
import emirkuljanin.one.ring.ui.resources.signal_title
import emirkuljanin.one.ring.ui.resources.signal_unreadable
import emirkuljanin.one.ring.ui.text.asString
import org.jetbrains.compose.resources.stringResource

/** Diagnostics → "The ring's asleep signal": what the awake time of an estimated night rests on. */
@Composable
fun AsleepSignalCard(state: AsleepSignalUiState) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.signal_title), style = MaterialTheme.typography.titleSmall)
            when (state) {
                AsleepSignalUiState.Loading -> Text("…", style = MaterialTheme.typography.bodyMedium)

                AsleepSignalUiState.Empty -> Text(
                    stringResource(Res.string.signal_none),
                    style = MaterialTheme.typography.bodyMedium,
                )

                AsleepSignalUiState.Unreadable -> Text(
                    stringResource(Res.string.signal_unreadable),
                    style = MaterialTheme.typography.bodyMedium,
                )

                is AsleepSignalUiState.Content -> {
                    Text(stringResource(Res.string.signal_hint), style = MaterialTheme.typography.bodySmall)
                    state.rows.forEach { row ->
                        Column {
                            Text(row.name.asString(), style = MaterialTheme.typography.bodyMedium)
                            Text(row.details.asString(), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
