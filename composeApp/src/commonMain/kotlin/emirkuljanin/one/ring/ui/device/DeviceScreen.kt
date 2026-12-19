package emirkuljanin.one.ring.ui.device

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.shell.ComingSoonCard

/**
 * Device tab: a real screen from the start (docs/product.md → App shell). Sections arrive with
 * their features; until then they're "Coming soon" cards. Diagnostics is at the bottom.
 */
@Composable
fun DeviceScreen(isDemo: Boolean, onDiagnostics: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Device", style = MaterialTheme.typography.headlineMedium)
        if (isDemo) {
            Text("Showing demo data (synthetic, no ring).", style = MaterialTheme.typography.bodyMedium)
        }
        ComingSoonCard("Ring and battery", "serial, firmware, battery and its history")
        ComingSoonCard("Sync", "pull to refresh, last sync, progress")
        ComingSoonCard("Pair ring", "pairing day: both phones (ADR 0004)")
        ComingSoonCard("Data export", "save ring.db to a file (never includes the key)")
        ComingSoonCard("Ring key", "back up or import the auth key")
        Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onDiagnostics)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Diagnostics", style = MaterialTheme.typography.titleSmall)
                Text("Rust core version and platform", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
