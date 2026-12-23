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

/** The Device tab's "Ring and battery" section. */
@Composable
fun RingStatusCard(state: RingStatusUiState, onRetry: () -> Unit) = ChartCard {
    Text("Ring and battery", style = MaterialTheme.typography.titleMedium)
    when (state) {
        RingStatusUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))

        is RingStatusUiState.Empty -> Text(state.message, style = MaterialTheme.typography.bodyMedium)

        is RingStatusUiState.Error -> {
            ProblemText(state.message)
            SecondaryButton(onClick = onRetry) { Text("Retry") }
        }

        is RingStatusUiState.Content -> {
            if (state.battery == null) {
                Text("No battery level yet: sync again later", style = MaterialTheme.typography.bodyMedium)
            } else {
                BatterySection(state.battery)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Metric("Serial", state.serial)
                Metric("Firmware", state.firmware)
                Metric("Events stored", state.storedEvents)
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
            Text(battery.level, style = MaterialTheme.typography.displaySmall)
            if (battery.isStale) StaleBadge()
        }
        Text("Battery · ${battery.recorded}", style = MaterialTheme.typography.bodyMedium)
    }
    battery.history?.let {
        Text(
            "Battery level in %",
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
        "May be out of date",
        Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelMedium,
    )
}
