package emirkuljanin.one.ring.ui.sleep

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.core.domain.model.Hypnogram
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.SleepStage
import emirkuljanin.one.ring.core.domain.model.StageMinutes
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.ui.components.message
import emirkuljanin.one.ring.ui.components.whileReading
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus

/** Synthetic UiStates for previews and screenshot checks. Never real data. */
internal object SleepPreviewData {
    val today = LocalDate(2026, 12, 18)
    private const val TODAY_0652 = 1_797_576_720L // 2026-12-18 06:52 UTC
    private const val DAY_S = 86_400L

    val empty: SleepUiState = SleepUiState.Empty(NoDataReason.NotPaired.message())
    val error: SleepUiState = SleepUiState.Error(RingError.Query("couldn't decode the summary").whileReading())
    val content: SleepUiState = state(nights())

    /** Has a stretch without a stage, so upstream gives no total and no efficiency. */
    val partlyStagedNight: Night
        get() {
            val night = night(0)
            val hypnogram = night.hypnogram!!
            val epochs = hypnogram.epochs.mapIndexed { i, stage -> stage.takeIf { i !in 300..420 } }
            return night.copy(
                hypnogram = hypnogram.copy(epochs = epochs),
                stageMinutes = StageMinutes.fromEpochs(epochs),
                asleepMin = null,
                efficiencyPct = null,
            )
        }

    /** Last night is only partly staged, and the night before has no stages at all. */
    val incomplete: SleepUiState = state(
        nights().dropLast(2) +
            night(1).copy(hypnogram = null, stageMinutes = null, asleepMin = null, efficiencyPct = null) +
            partlyStagedNight,
    )

    /** The ring sent no stages for last night, so they are an estimate. */
    val estimated: SleepUiState = state(nights().dropLast(1) + night(0).copy(stagesEstimated = true))

    /** The newest night is a month old, so the 14-night chart has nothing to show. */
    val old: SleepUiState = state(listOf(night(30)))

    /** The night three days ago is picked. */
    val olderPicked: SleepUiState = state(nights(), picked = today.minus(DatePeriod(days = 3)))

    private fun state(nights: List<Night>, picked: LocalDate? = null) =
        sleepContent(Summary(nights, generatedAt = null), picked, today, TimeZone.UTC)

    /** 20 nights with one gap, five nights ago. */
    fun nights(): List<Night> = (19 downTo 0).filter { it != 5 }.map(::night)

    private fun night(daysAgo: Int): Night {
        // Whole blocks of (stage, minutes): a tidy night whose totals are easy to check by hand.
        val blocks = listOf(
            SleepStage.Awake to 10, SleepStage.Light to 25, SleepStage.Deep to 40, SleepStage.Light to 35,
            SleepStage.Rem to 15, SleepStage.Awake to 4, SleepStage.Light to 50, SleepStage.Deep to 25,
            SleepStage.Light to 30, SleepStage.Rem to 30, SleepStage.Light to 60, SleepStage.Rem to 45,
            SleepStage.Awake to 6, SleepStage.Light to 45 + daysAgo * 7 % 40, SleepStage.Rem to 32,
        )
        val epochs = blocks.flatMap { (stage, minutes) -> List(minutes * 2) { stage } }
        val end = TODAY_0652 - daysAgo * DAY_S
        val start = end - epochs.size * Hypnogram.EPOCH_S
        val minutes = StageMinutes.fromEpochs(epochs)!!
        return Night(
            wakeDate = today.minus(DatePeriod(days = daysAgo)),
            startUnixS = start,
            endUnixS = end,
            inBedHours = epochs.size / 120.0,
            asleepMin = minutes.asleep,
            efficiencyPct = minutes.asleep / (minutes.asleep + minutes.awake) * 100,
            restingHrBpm = 52.0,
            hrvRmssdMs = 48.0,
            spo2Percent = 96.0,
            skinTemperatureC = 33.8 + daysAgo * 5 % 7 / 10.0 + if (daysAgo == 0) 0.4 else 0.0,
            hypnogram = Hypnogram(start, epochs),
            stageMinutes = minutes,
        )
    }
}
