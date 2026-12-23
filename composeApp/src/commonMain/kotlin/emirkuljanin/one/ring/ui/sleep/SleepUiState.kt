package emirkuljanin.one.ring.ui.sleep

import emirkuljanin.one.ring.core.domain.model.SleepStage
import emirkuljanin.one.ring.ui.charts.BarsModel
import emirkuljanin.one.ring.ui.charts.HypnogramModel
import emirkuljanin.one.ring.ui.components.DayPicker
import emirkuljanin.one.ring.ui.components.ScoreCard
import kotlinx.datetime.LocalDate

/** What the Sleep screen renders. All values are UI-ready (compose-ui skill). */
sealed interface SleepUiState {
    data object Loading : SleepUiState
    data class Empty(val message: String) : SleepUiState
    data class Error(val message: String) : SleepUiState
    data class Content(
        val picker: DayPicker,
        val night: NightDetails,
        val rest: ScoreCard,
        val trend: SleepTrend,
        val temperature: TemperatureTrend,
    ) : SleepUiState
}

/** The chosen night. Missing values are "—". */
data class NightDetails(
    val asleep: String,
    val inBed: String,
    val efficiency: String,
    val bedtime: String,
    val wakeTime: String,
    /** `null` when the night has no stages over time. */
    val hypnogram: HypnogramModel?,
    /** Empty when nothing is known about the stages. */
    val stages: List<StageTotal>,
    /** Says why the stages are missing or incomplete. */
    val note: String?,
)

data class StageTotal(
    val stage: SleepStage,
    val duration: String,
    val share: String,
)

/** Time asleep per night, stacked by stage. [emptyNote] replaces the chart when no night has anything to draw. */
data class SleepTrend(
    val dates: List<LocalDate>,
    val bars: BarsModel,
    val emptyNote: String?,
)
