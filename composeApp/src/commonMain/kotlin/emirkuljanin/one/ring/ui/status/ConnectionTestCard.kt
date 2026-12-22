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

/** Diagnostics → "Test connection". Tier 0: it reads the serial and changes nothing on the ring. */
@Composable
fun ConnectionTestCard(state: ConnectionTestUiState, onRun: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Test connection", style = MaterialTheme.typography.titleSmall)
            Text(
                "Connects over Bluetooth and reads the ring's serial. It changes nothing on the ring.",
                style = MaterialTheme.typography.bodySmall,
            )
            // Bonding belongs to the approved first pairing (ADR 0004), so the test must not start one.
            Text(
                "If the phone asks to pair, tap Cancel: pairing waits for pairing day.",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val running = state == ConnectionTestUiState.Running
                Button(onClick = onRun, enabled = !running) { Text("Test connection") }
                if (running) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
            if (state is ConnectionTestUiState.Done) {
                val colors = MaterialTheme.colorScheme
                Text(
                    state.message,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.isError) colors.error else colors.onSurfaceVariant,
                )
            }
        }
    }
}
