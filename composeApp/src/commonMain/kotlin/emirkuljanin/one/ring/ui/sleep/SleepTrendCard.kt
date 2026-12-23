package emirkuljanin.one.ring.ui.sleep

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.core.domain.model.SleepStage
import emirkuljanin.one.ring.ui.charts.BarsChart
import emirkuljanin.one.ring.ui.charts.PARTIAL_STROKE
import emirkuljanin.one.ring.ui.charts.label
import emirkuljanin.one.ring.ui.components.ChartCard
import emirkuljanin.one.ring.ui.components.ChartTitle
import emirkuljanin.one.ring.ui.components.LegendItem
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.sleep_trend_parts_missing
import emirkuljanin.one.ring.ui.resources.sleep_trend_subtitle
import emirkuljanin.one.ring.ui.resources.sleep_trend_title
import emirkuljanin.one.ring.ui.text.asString
import emirkuljanin.one.ring.ui.theme.LocalChartColors
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource

/** The last 14 nights. Tapping a bar picks its night. */
@Composable
internal fun TrendCard(trend: SleepTrend, onSelect: (LocalDate) -> Unit) = ChartCard {
    val colors = LocalChartColors.current.stages
    ChartTitle(
        stringResource(Res.string.sleep_trend_title, trend.dates.size),
        stringResource(Res.string.sleep_trend_subtitle),
    )
    if (trend.emptyNote != null) {
        Text(trend.emptyNote.asString(), style = MaterialTheme.typography.bodyMedium)
    } else {
        BarsChart(trend.bars, asleepStages.map { colors[it] }, onSelect = { onSelect(trend.dates[it]) })
        TrendLegend(trend)
    }
}

@Composable
private fun TrendLegend(trend: SleepTrend) {
    val colors = LocalChartColors.current.stages
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        asleepStages.forEach { stage ->
            LegendItem(stringResource(stage.label)) { Swatch(stage) }
        }
        if (trend.bars.bars.any { it.partial }) {
            LegendItem(stringResource(Res.string.sleep_trend_parts_missing)) {
                Box(Modifier.size(12.dp).border(PARTIAL_STROKE, colors[SleepStage.Light], RoundedCornerShape(3.dp)))
            }
        }
    }
}

@Composable
internal fun Swatch(stage: SleepStage) =
    Box(Modifier.size(12.dp).background(LocalChartColors.current.stages[stage], RoundedCornerShape(3.dp)))
