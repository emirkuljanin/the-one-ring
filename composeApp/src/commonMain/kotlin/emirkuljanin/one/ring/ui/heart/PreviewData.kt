package emirkuljanin.one.ring.ui.heart

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.NoDataReason
import emirkuljanin.one.ring.core.domain.model.HourHeartRate
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.ui.components.message
import emirkuljanin.one.ring.ui.components.whileReading
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/** Sample states for previews and UI tests. All values are synthetic. */
internal object HeartPreviewData {
    val today = LocalDate(2026, 12, 18)

    val empty: HeartUiState = HeartUiState.Empty(NoDataReason.NotPaired.message())
    val error: HeartUiState = HeartUiState.Error(RingError.Query("couldn't decode the summary").whileReading())
    val content: HeartUiState = heartContent(nights(), today, Result.success(hours()).toTodayByHour())

    /** Three nights: a line, but no usual range yet. Nothing measured today. */
    val firstNights: HeartUiState =
        heartContent(nights().takeLast(3), today, Result.success(emptyList<HourHeartRate>()).toTodayByHour())

    /** 45 nights without two of them, nine and ten nights ago. */
    fun nights(): List<Night> = (44 downTo 0).filter { it !in 9..10 }.map { night(it) }

    fun night(daysAgo: Int, restingHr: Double? = 50.0 + daysAgo * 5 % 7, hrv: Double? = 44.0 + daysAgo * 11 % 17) =
        Night(
            wakeDate = today.minus(DatePeriod(days = daysAgo)),
            startUnixS = null,
            endUnixS = null,
            inBedHours = 7.8,
            asleepMin = 432.0,
            efficiencyPct = 92.0,
            restingHrBpm = restingHr,
            hrvRmssdMs = hrv,
            spo2Percent = null,
        )

    /** Midnight to 14:00, without 11:00. */
    fun hours(): List<HourHeartRate> = (0..14).filter { it != 11 }.map { hour ->
        val middle = if (hour < 7) 51.0 + hour % 3 else 68.0 + hour * 5 % 14
        HourHeartRate(hour, middle - 5, middle + if (hour < 7) 7 else 21, middle)
    }
}
