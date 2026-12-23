package emirkuljanin.one.ring.ui.ring

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.charts.TimeCurveChart
import emirkuljanin.one.ring.ui.components.ChartCard
import emirkuljanin.one.ring.ui.components.Metric
import emirkuljanin.one.ring.ui.components.ProblemText
import emirkuljanin.one.ring.ui.components.SecondaryButton
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.retry
import emirkuljanin.one.ring.ui.resources.ring_battery_chart
import emirkuljanin.one.ring.ui.resources.ring_battery_read
import emirkuljanin.one.ring.ui.resources.ring_battery_stale
import emirkuljanin.one.ring.ui.resources.ring_events_stored
import emirkuljanin.one.ring.ui.resources.ring_firmware
import emirkuljanin.one.ring.ui.resources.ring_no_battery
import emirkuljanin.one.ring.ui.resources.ring_serial
import emirkuljanin.one.ring.ui.resources.ring_title
import emirkuljanin.one.ring.ui.text.asString
import org.jetbrains.compose.resources.stringResource

/** The Device tab's "Ring and battery" section. */
@Composable
fun RingStatusCard(state: RingStatusUiState, onRetry: () -> Unit) = ChartCard {
    Text(stringResource(Res.string.ring_title), style = MaterialTheme.typography.titleMedium)
    when (state) {
        RingStatusUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))

        is RingStatusUiState.Empty -> Text(state.message.asString(), style = MaterialTheme.typography.bodyMedium)

        is RingStatusUiState.Error -> {
            ProblemText(state.message.asString())
            SecondaryButton(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
        }

        is RingStatusUiState.Content -> {
            if (state.battery == null) {
                Text(stringResource(Res.string.ring_no_battery), style = MaterialTheme.typography.bodyMedium)
            } else {
                BatterySection(state.battery)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Metric(stringResource(Res.string.ring_serial), state.serial)
                Metric(stringResource(Res.string.ring_firmware), state.firmware)
                Metric(stringResource(Res.string.ring_events_stored), state.storedEvents)
            }
        }
    }
}

@Composable
private fun BatterySection(battery: BatteryStatus) {
    Column {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(battery.level.asString(), style = MaterialTheme.typography.displaySmall)
            if (battery.isStale) StaleBadge()
        }
        Text(
            stringResource(Res.string.ring_battery_read, battery.recorded.asString()),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    battery.history?.let {
        Text(
            stringResource(Res.string.ring_battery_chart),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TimeCurveChart(it)
    }
}

@Composable
private fun StaleBadge() = Surface(
    color = MaterialTheme.colorScheme.tertiaryContainer,
    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    shape = MaterialTheme.shapes.small,
) {
    Text(
        stringResource(Res.string.ring_battery_stale),
        Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium,
    )
}
