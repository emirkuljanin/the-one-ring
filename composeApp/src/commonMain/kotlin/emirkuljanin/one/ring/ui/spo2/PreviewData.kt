package emirkuljanin.one.ring.ui.spo2

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.model.TimedValue
import emirkuljanin.one.ring.ui.components.message
import emirkuljanin.one.ring.ui.components.whileReading
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus

/** Sample states for previews and UI tests. All values are synthetic. */
internal object Spo2PreviewData {
    val today = LocalDate(2026, 12, 18)
    private const val TODAY_0652 = 1_797_576_720L // 2026-12-18 06:52 UTC
    private const val DAY_S = 86_400L
    private const val IN_BED_S = 27_360L // 7 h 36 min, so the night starts at 23:16
    private const val STEP_S = 114L // 240 samples

    val empty: Spo2UiState = Spo2UiState.Empty(NoDataReason.NotPaired.message())
    val error: Spo2UiState = Spo2UiState.Error(RingError.Query("couldn't decode the summary").whileReading())
    val content: Spo2UiState = state(nights())

    /** Without values for twelve nights: the core says "off" after ten days. */
    val off: Spo2UiState = state(
        (44 downTo 12).map { night(it) } + (11 downTo 0).map { night(it, average = null) },
        measurementOn = false,
    )

    /** The same nights, and the ring says that it's off. */
    val switchedOff: Spo2UiState = state(
        (44 downTo 12).map { night(it) } + (11 downTo 0).map { night(it, average = null) },
        measurementOn = false,
        ringMeasures = false,
    )

    /** Never measured. */
    val neverMeasured: Spo2UiState = state(listOf(night(0, average = null)), measurementOn = false)

    private fun state(nights: List<Night>, measurementOn: Boolean = true, ringMeasures: Boolean? = null) =
        Summary(nights, null, measurementOn).toSpo2Content(today, TimeZone.UTC, ringMeasures)

    /** 45 nights without two of them, nine and ten nights ago. */
    fun nights(): List<Night> = (44 downTo 0).filter { it !in 9..10 }.map { night(it) }

    fun night(daysAgo: Int, average: Double? = 95.0 + daysAgo * 5 % 4): Night {
        val end = TODAY_0652 - daysAgo * DAY_S
        return Night(
            wakeDate = today.minus(DatePeriod(days = daysAgo)),
            startUnixS = end - IN_BED_S,
            endUnixS = end,
            inBedHours = 7.6,
            asleepMin = 420.0,
            efficiencyPct = 92.0,
            restingHrBpm = 52.0,
            hrvRmssdMs = 48.0,
            spo2Percent = average,
            spo2Curve = average?.let { curve(end - IN_BED_S, it) }.orEmpty(),
        )
    }

    /** Around [average], with three dips and half an hour without samples. */
    private fun curve(start: Long, average: Double) = (0 until 240).filter { it !in 130..145 }.map { i ->
        val dip = if (i in 60..62 || i in 101..104 || i in 200..201) 5 else 0
        TimedValue(start + i * STEP_S, average + (i / 5 * 7 % 3 - 1) - dip)
    }
}
