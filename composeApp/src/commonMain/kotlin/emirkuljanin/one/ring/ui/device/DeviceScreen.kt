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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import emirkuljanin.one.ring.ui.components.ScreenTitle
import emirkuljanin.one.ring.ui.components.SecondaryButton
import emirkuljanin.one.ring.ui.export.ExportCard
import emirkuljanin.one.ring.ui.export.ExportUiState
import emirkuljanin.one.ring.ui.export.ExportViewModel
import emirkuljanin.one.ring.ui.measurements.MeasurementsCard
import emirkuljanin.one.ring.ui.measurements.MeasurementsUiState
import emirkuljanin.one.ring.ui.measurements.MeasurementsViewModel
import emirkuljanin.one.ring.ui.ring.RingStatusCard
import emirkuljanin.one.ring.ui.ring.RingStatusUiState
import emirkuljanin.one.ring.ui.ring.RingStatusViewModel

/** Where the Device tab's sections lead. */
class DeviceNavigation(
    val onPair: () -> Unit = {},
    val onBackUpKey: () -> Unit = {},
    val onImportKey: () -> Unit = {},
    val onDetails: () -> Unit = {},
    val onDiagnostics: () -> Unit = {},
)

/** What the tab does itself. */
class DeviceActions(
    val onSyncNow: () -> Unit = {},
    val onReloadRing: () -> Unit = {},
    val onDemoChange: (Boolean) -> Unit = {},
    val onExport: () -> Unit = {},
    val onSwitchMeasurements: (on: Boolean) -> Unit = {},
)

/** Stateful entry: collects the ViewModels' states and forwards events. */
@Composable
fun DeviceScreen(
    viewModel: DeviceViewModel,
    ringStatusViewModel: RingStatusViewModel,
    exportViewModel: ExportViewModel,
    measurementsViewModel: MeasurementsViewModel,
    navigation: DeviceNavigation,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ringStatus by ringStatusViewModel.state.collectAsStateWithLifecycle()
    val export by exportViewModel.state.collectAsStateWithLifecycle()
    val measurements by measurementsViewModel.state.collectAsStateWithLifecycle()
    DeviceContent(
        state = state,
        actions = DeviceActions(
            onSyncNow = viewModel::syncNow,
            onReloadRing = ringStatusViewModel::retry,
            onDemoChange = viewModel::setDemo,
            onExport = exportViewModel::export,
            onSwitchMeasurements = measurementsViewModel::switchMeasurements,
        ),
        navigation = navigation,
        ringStatus = ringStatus,
        export = export,
        measurements = measurements,
    )
}

/**
 * Device tab: the ring, its sync and key, and the app's own settings. Diagnostics is at the bottom.
 * Pull to refresh runs a sync.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceContent(
    state: DeviceUiState,
    actions: DeviceActions,
    navigation: DeviceNavigation = DeviceNavigation(),
    ringStatus: RingStatusUiState = RingStatusUiState.Loading,
    export: ExportUiState = ExportUiState(),
    measurements: MeasurementsUiState = MeasurementsUiState.Hidden,
) {
    PullToRefreshBox(
        isRefreshing = state.sync.isSyncing,
        onRefresh = actions.onSyncNow,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenTitle("Device", state.isDemo)
            RingStatusCard(ringStatus, actions.onReloadRing)
            SyncSection(state.sync, actions.onSyncNow)
            MeasurementsCard(measurements, actions.onSwitchMeasurements)
            LinkCard("Pair ring", state.ring.pairingDetail(), navigation.onPair)
            RingKeySection(state.ring, navigation)
            LinkCard("Your details", "Weight, birth year and sex, for your calories", navigation.onDetails)
            ExportCard(export, actions.onExport)
            DemoSwitch(state.isDemo, enabled = !state.sync.isSyncing, actions.onDemoChange)
            LinkCard("Diagnostics", "Rust core version, platform and connection test", navigation.onDiagnostics)
        }
    }
}

private fun RingCard.pairingDetail(): String =
    if (serialTail == null) "Not paired yet" else "Linked to ring $serialTail"

@Composable
private fun LinkCard(title: String, detail: String, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun RingKeySection(ring: RingCard, navigation: DeviceNavigation) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Ring key", style = MaterialTheme.typography.titleSmall)
            if (ring.needsBackup) {
                Text(
                    "Your new key isn't backed up yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryButton(onClick = navigation.onBackUpKey, enabled = ring.serialTail != null) { Text("Back up") }
                SecondaryButton(onClick = navigation.onImportKey) { Text("Import") }
            }
        }
    }
}

@Composable
private fun DemoSwitch(isDemo: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .toggleable(value = isDemo, enabled = enabled, role = Role.Switch, onValueChange = onChange)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Demo data", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (isDemo) "Showing made-up data, no ring" else "Off: the app uses your real ring",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(checked = isDemo, onCheckedChange = null, enabled = enabled)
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
