package emirkuljanin.one.ring.ui.status

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.test_detail
import emirkuljanin.one.ring.ui.resources.test_do_not_pair
import emirkuljanin.one.ring.ui.resources.test_title
import emirkuljanin.one.ring.ui.text.asString
import org.jetbrains.compose.resources.stringResource

/** Diagnostics → "Test connection". Tier 0: it reads the serial and changes nothing on the ring. */
@Composable
fun ConnectionTestCard(state: ConnectionTestUiState, onRun: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.test_title), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(Res.string.test_detail),
                style = MaterialTheme.typography.bodySmall,
            )
            // Bonding belongs to the approved first pairing (ADR 0004), so the test must not start one.
            Text(
                stringResource(Res.string.test_do_not_pair),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val running = state == ConnectionTestUiState.Running
                Button(onClick = onRun, enabled = !running) { Text(stringResource(Res.string.test_title)) }
                if (running) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
            if (state is ConnectionTestUiState.Done) {
                val colors = MaterialTheme.colorScheme
                Text(
                    state.message.asString(),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.isError) colors.error else colors.onSurfaceVariant,
                )
            }
        }
    }
}
