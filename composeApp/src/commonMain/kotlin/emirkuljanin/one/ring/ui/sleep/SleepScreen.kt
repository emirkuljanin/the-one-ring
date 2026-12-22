package emirkuljanin.one.ring.ui.sleep

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import emirkuljanin.one.ring.core.domain.model.SleepStage
import emirkuljanin.one.ring.ui.charts.BarsChart
import emirkuljanin.one.ring.ui.charts.HypnogramChart
import emirkuljanin.one.ring.ui.charts.PARTIAL_STROKE
import emirkuljanin.one.ring.ui.charts.label
import emirkuljanin.one.ring.ui.components.Metric
import emirkuljanin.one.ring.ui.components.ScreenTitle
import emirkuljanin.one.ring.ui.theme.LocalStageColors
import kotlinx.datetime.LocalDate

/** Stateful entry: collects the ViewModel's state and forwards events. */
@Composable
fun SleepScreen(viewModel: SleepViewModel, isDemo: Boolean) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SleepContent(state, isDemo, onSelect = viewModel::select, onRetry = viewModel::retry)
}

/** Stateless content: previewable from [SleepPreviewData]. */
@Composable
fun SleepContent(
    state: SleepUiState,
    isDemo: Boolean,
    onSelect: (LocalDate) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenTitle("Sleep", isDemo)
        when (state) {
            SleepUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))

            is SleepUiState.Empty -> Text(state.message, style = MaterialTheme.typography.bodyLarge)

            is SleepUiState.Error -> {
                Text(state.message, color = MaterialTheme.colorScheme.error)
                Button(onClick = onRetry) { Text("Retry") }
            }

            is SleepUiState.Content -> {
                NightPickerRow(state.picker, onSelect)
                NightCard(state.night)
                TrendCard(state.trend, onSelect)
            }
        }
    }
}

/** ‹ and › step through the nights; the title opens the whole list. */
@Composable
private fun NightPickerRow(picker: NightPicker, onSelect: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Step("‹", "Previous night", picker.older, onSelect)
        Box {
            TextButton(
                onClick = { open = true },
                // The gold accent is too faint for text on a light background.
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            ) {
                Text("${picker.selected.label} ▾", style = MaterialTheme.typography.titleMedium)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                picker.nights.forEach { night ->
                    DropdownMenuItem(
                        text = { Text(night.label) },
                        onClick = {
                            open = false
                            onSelect(night.wakeDate)
                        },
                    )
                }
            }
        }
        Step("›", "Next night", picker.newer, onSelect)
    }
}

@Composable
private fun Step(glyph: String, description: String, target: NightOption?, onSelect: (LocalDate) -> Unit) {
    IconButton(onClick = { target?.let { onSelect(it.wakeDate) } }, enabled = target != null) {
        Text(
            glyph,
            Modifier.clearAndSetSemantics { contentDescription = description },
            style = MaterialTheme.typography.headlineMedium,
        )
    }
}

@Composable
private fun NightCard(night: NightDetails) = ChartCard {
    Column {
        Text(night.asleep, style = MaterialTheme.typography.displaySmall)
        Text(
            "asleep · ${night.inBed} in bed · ${night.efficiency} efficiency",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Metric("Bedtime", night.bedtime)
        Metric("Wake time", night.wakeTime)
    }
    night.hypnogram?.let { HypnogramChart(it) }
    night.note?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    night.stages.forEach { StageRow(it) }
}

@Composable
private fun StageRow(total: StageTotal) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Swatch(total.stage)
        Text(total.stage.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(total.duration, style = MaterialTheme.typography.bodyMedium)
        Text(
            "· ${total.share}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TrendCard(trend: SleepTrend, onSelect: (LocalDate) -> Unit) = ChartCard {
    val colors = LocalStageColors.current
    Column {
        Text("Last ${trend.dates.size} nights", style = MaterialTheme.typography.titleMedium)
        Text(
            "Hours asleep, by stage",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    BarsChart(trend.bars, asleepStages.map { colors[it] }, onSelect = { onSelect(trend.dates[it]) })
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        asleepStages.forEach { stage ->
            LegendItem(stage.label) { Swatch(stage) }
        }
        if (trend.bars.bars.any { it.partial }) {
            LegendItem("Parts missing") {
                Box(Modifier.size(12.dp).border(PARTIAL_STROKE, colors[SleepStage.Light], RoundedCornerShape(3.dp)))
            }
        }
    }
}

@Composable
private fun LegendItem(label: String, mark: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        mark()
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

/** On the plain surface colour: the lightest stage colour needs the contrast. */
@Composable
private fun ChartCard(content: @Composable ColumnScope.() -> Unit) = OutlinedCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
private fun Swatch(stage: SleepStage) =
    Box(Modifier.size(12.dp).background(LocalStageColors.current[stage], RoundedCornerShape(3.dp)))
