package emirkuljanin.one.ring.ui.device

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import emirkuljanin.one.ring.ui.shell.ComingSoonCard

/** Stateful entry: collects the ViewModel's state and forwards events. */
@Composable
fun DeviceScreen(viewModel: DeviceViewModel, onDiagnostics: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    DeviceContent(state = state, onSyncNow = viewModel::syncNow, onDiagnostics = onDiagnostics)
}

/**
 * Device tab: a real screen from the start (docs/product.md → App shell). Sections arrive with
 * their features; until then they're "Coming soon" cards. Diagnostics is at the bottom.
 * Pull to refresh runs a sync.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceContent(state: DeviceUiState, onSyncNow: () -> Unit, onDiagnostics: () -> Unit) {
    PullToRefreshBox(isRefreshing = state.sync.isSyncing, onRefresh = onSyncNow, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Device", style = MaterialTheme.typography.headlineMedium)
            if (state.isDemo) {
                Text("Showing demo data (synthetic, no ring).", style = MaterialTheme.typography.bodyMedium)
            }
            ComingSoonCard("Ring and battery", "serial, firmware, battery and its history")
            SyncSection(state.sync, onSyncNow)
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
}

@Composable
private fun SyncSection(card: SyncCard, onSyncNow: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Sync", style = MaterialTheme.typography.titleSmall)
            Text("Last sync: ${card.lastSync}", style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onSyncNow, enabled = !card.isSyncing) { Text("Sync now") }
                if (card.isSyncing) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    card.progress?.let {
                        Text(
                            it,
                            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            if (!card.isSyncing && card.result != null) {
                val colors = MaterialTheme.colorScheme
                Text(
                    card.result,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (card.resultIsError) colors.error else colors.onSurfaceVariant,
                )
            }
            if (!card.isSyncing && card.notice != null) {
                Text(
                    card.notice,
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
