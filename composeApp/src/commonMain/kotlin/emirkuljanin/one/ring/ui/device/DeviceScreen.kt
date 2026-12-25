package emirkuljanin.one.ring.ui.device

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
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import emirkuljanin.one.ring.ui.components.CardLink
import emirkuljanin.one.ring.ui.components.LinkCard
import emirkuljanin.one.ring.ui.components.LinkTitle
import emirkuljanin.one.ring.ui.components.ScreenTitle
import emirkuljanin.one.ring.ui.components.SecondaryButton
import emirkuljanin.one.ring.ui.export.ExportCard
import emirkuljanin.one.ring.ui.export.ExportUiState
import emirkuljanin.one.ring.ui.export.ExportViewModel
import emirkuljanin.one.ring.ui.measurements.MeasurementsCard
import emirkuljanin.one.ring.ui.measurements.MeasurementsUiState
import emirkuljanin.one.ring.ui.measurements.MeasurementsViewModel
import emirkuljanin.one.ring.ui.measurements.StepDataCard
import emirkuljanin.one.ring.ui.measurements.StepDataUiState
import emirkuljanin.one.ring.ui.measurements.StepDataViewModel
import emirkuljanin.one.ring.ui.reminders.RemindersCard
import emirkuljanin.one.ring.ui.reminders.RemindersUiState
import emirkuljanin.one.ring.ui.reminders.RemindersViewModel
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.demo_data
import emirkuljanin.one.ring.ui.resources.details_title
import emirkuljanin.one.ring.ui.resources.device_back_up
import emirkuljanin.one.ring.ui.resources.device_demo_off
import emirkuljanin.one.ring.ui.resources.device_demo_on
import emirkuljanin.one.ring.ui.resources.device_details_hint
import emirkuljanin.one.ring.ui.resources.device_diagnostics
import emirkuljanin.one.ring.ui.resources.device_diagnostics_hint
import emirkuljanin.one.ring.ui.resources.device_key_not_saved
import emirkuljanin.one.ring.ui.resources.device_last_sync
import emirkuljanin.one.ring.ui.resources.device_linked
import emirkuljanin.one.ring.ui.resources.device_not_paired
import emirkuljanin.one.ring.ui.resources.device_pair
import emirkuljanin.one.ring.ui.resources.device_sync
import emirkuljanin.one.ring.ui.resources.key_import_button
import emirkuljanin.one.ring.ui.resources.ring_key
import emirkuljanin.one.ring.ui.resources.sync_now
import emirkuljanin.one.ring.ui.resources.tab_device
import emirkuljanin.one.ring.ui.ring.RingStatusCard
import emirkuljanin.one.ring.ui.ring.RingStatusUiState
import emirkuljanin.one.ring.ui.ring.RingStatusViewModel
import emirkuljanin.one.ring.ui.shell.clearOfTabBar
import emirkuljanin.one.ring.ui.text.asString
import org.jetbrains.compose.resources.stringResource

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
    val onSwitchStepData: (on: Boolean) -> Unit = {},
    val onSwitchReminders: (on: Boolean) -> Unit = {},
)

/** Stateful entry: collects the ViewModels' states and forwards events. */
@Composable
fun DeviceScreen(
    viewModel: DeviceViewModel,
    ringStatusViewModel: RingStatusViewModel,
    exportViewModel: ExportViewModel,
    measurementsViewModel: MeasurementsViewModel,
    stepDataViewModel: StepDataViewModel,
    remindersViewModel: RemindersViewModel,
    navigation: DeviceNavigation,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val ringStatus by ringStatusViewModel.state.collectAsStateWithLifecycle()
    val export by exportViewModel.state.collectAsStateWithLifecycle()
    val measurements by measurementsViewModel.state.collectAsStateWithLifecycle()
    val stepData by stepDataViewModel.state.collectAsStateWithLifecycle()
    val reminders by remindersViewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(remindersViewModel) {
        remindersViewModel.checkAllowed() // the user may come back from the phone's settings
        onPauseOrDispose { }
    }
    DeviceContent(
        state = state,
        actions = DeviceActions(
            onSyncNow = viewModel::syncNow,
            onReloadRing = ringStatusViewModel::retry,
            onDemoChange = viewModel::setDemo,
            onExport = exportViewModel::export,
            onSwitchMeasurements = measurementsViewModel::switchMeasurements,
            onSwitchStepData = stepDataViewModel::switchStepData,
            onSwitchReminders = remindersViewModel::setOn,
        ),
        navigation = navigation,
        ringStatus = ringStatus,
        export = export,
        measurements = measurements,
        stepData = stepData,
        reminders = reminders,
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
    stepData: StepDataUiState = StepDataUiState.Hidden,
    reminders: RemindersUiState = RemindersUiState(),
) {
    PullToRefreshBox(
        isRefreshing = state.sync.isSyncing,
        onRefresh = actions.onSyncNow,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).clearOfTabBar().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenTitle(stringResource(Res.string.tab_device), state.isDemo)
            RingStatusCard(ringStatus, actions.onReloadRing)
            SyncSection(state.sync, actions.onSyncNow)
            MeasurementsCard(measurements, actions.onSwitchMeasurements)
            StepDataCard(stepData, actions.onSwitchStepData)
            RemindersCard(reminders, actions.onSwitchReminders)
            ScreenLink(stringResource(Res.string.device_pair), state.ring.pairingDetail(), navigation.onPair)
            RingKeySection(state.ring, navigation)
            ScreenLink(
                stringResource(Res.string.details_title),
                stringResource(Res.string.device_details_hint),
                navigation.onDetails,
            )
            ExportCard(export, actions.onExport)
            DemoSwitch(state.isDemo, enabled = !state.sync.isSyncing, actions.onDemoChange)
            ScreenLink(
                stringResource(Res.string.device_diagnostics),
                stringResource(Res.string.device_diagnostics_hint),
                navigation.onDiagnostics,
            )
        }
    }
}

@Composable
private fun RingCard.pairingDetail(): String = if (serialTail == null) {
    stringResource(Res.string.device_not_paired)
} else {
    stringResource(Res.string.device_linked, serialTail)
}

@Composable
private fun ScreenLink(title: String, detail: String, onClick: () -> Unit) {
    val link = CardLink(onOpen = onClick)
    LinkCard(link) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            LinkTitle(link) { Text(title, style = MaterialTheme.typography.titleSmall) }
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun RingKeySection(ring: RingCard, navigation: DeviceNavigation) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.ring_key), style = MaterialTheme.typography.titleSmall)
            if (ring.needsBackup) {
                Text(
                    stringResource(Res.string.device_key_not_saved),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SecondaryButton(onClick = navigation.onBackUpKey, enabled = ring.serialTail != null) {
                    Text(stringResource(Res.string.device_back_up))
                }
                SecondaryButton(onClick = navigation.onImportKey) { Text(stringResource(Res.string.key_import_button)) }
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
                Text(stringResource(Res.string.demo_data), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(if (isDemo) Res.string.device_demo_on else Res.string.device_demo_off),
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
            Text(stringResource(Res.string.device_sync), style = MaterialTheme.typography.titleSmall)
            Text(
                stringResource(Res.string.device_last_sync, card.lastSync.asString()),
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = onSyncNow, enabled = !card.isSyncing) { Text(stringResource(Res.string.sync_now)) }
                if (card.isSyncing) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    card.progress?.let {
                        Text(
                            it.asString(),
                            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            if (!card.isSyncing && card.result != null) {
                val colors = MaterialTheme.colorScheme
                Text(
                    card.result.asString(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (card.resultIsError) colors.error else colors.onSurfaceVariant,
                )
            }
            if (!card.isSyncing && card.notice != null) {
                Text(
                    card.notice.asString(),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
