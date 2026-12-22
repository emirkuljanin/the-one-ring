package emirkuljanin.one.ring.ui.sleep

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.core.domain.model.SleepStage
import emirkuljanin.one.ring.ui.charts.BarsChart
import emirkuljanin.one.ring.ui.charts.PARTIAL_STROKE
import emirkuljanin.one.ring.ui.charts.label
import emirkuljanin.one.ring.ui.theme.LocalStageColors
import kotlinx.datetime.LocalDate

/** The last 14 nights. Tapping a bar picks its night. */
@Composable
internal fun TrendCard(trend: SleepTrend, onSelect: (LocalDate) -> Unit) = ChartCard {
    val colors = LocalStageColors.current
    Column {
        Text("Last ${trend.dates.size} nights", style = MaterialTheme.typography.titleMedium)
        Text(
            "Hours asleep, by stage",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (trend.emptyNote != null) {
        Text(trend.emptyNote, style = MaterialTheme.typography.bodyMedium)
    } else {
        BarsChart(trend.bars, asleepStages.map { colors[it] }, onSelect = { onSelect(trend.dates[it]) })
        TrendLegend(trend)
    }
}

@Composable
private fun TrendLegend(trend: SleepTrend) {
    val colors = LocalStageColors.current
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
internal fun ChartCard(content: @Composable ColumnScope.() -> Unit) = OutlinedCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
internal fun Swatch(stage: SleepStage) =
    Box(Modifier.size(12.dp).background(LocalStageColors.current[stage], RoundedCornerShape(3.dp)))
