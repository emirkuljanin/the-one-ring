package emirkuljanin.one.ring.ui.export

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.components.ProblemText
import emirkuljanin.one.ring.ui.components.SecondaryButton
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.export_button
import emirkuljanin.one.ring.ui.resources.export_detail
import emirkuljanin.one.ring.ui.resources.export_title
import emirkuljanin.one.ring.ui.resources.try_again
import emirkuljanin.one.ring.ui.text.asString
import org.jetbrains.compose.resources.stringResource

/** The Device tab's "Data export" section. */
@Composable
fun ExportCard(state: ExportUiState, onExport: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.export_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(Res.string.export_detail),
                style = MaterialTheme.typography.bodySmall,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryButton(onClick = onExport, enabled = state.isAvailable && !state.isExporting) {
                    Text(stringResource(if (state.resultIsError) Res.string.try_again else Res.string.export_button))
                }
                if (state.isExporting) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
            state.hint?.let { Text(it.asString(), style = MaterialTheme.typography.bodyMedium) }
            state.result?.let {
                if (state.resultIsError) {
                    ProblemText(it.asString())
                } else {
                    Text(
                        it.asString(),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}
