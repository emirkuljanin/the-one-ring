package emirkuljanin.one.ring.core.domain

import emirkuljanin.one.ring.core.domain.model.Hypnogram
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.SleepStage.Awake
import emirkuljanin.one.ring.core.domain.model.SleepStage.Deep
import emirkuljanin.one.ring.core.domain.model.SleepStage.Light
import emirkuljanin.one.ring.core.domain.model.SleepStage.Rem
import emirkuljanin.one.ring.core.domain.model.StageMinutes
import emirkuljanin.one.ring.core.domain.model.StageRun
import emirkuljanin.one.ring.core.domain.trends.nightWindow
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SleepStagesTest {
    @Test
    fun runsJoinEqualEpochsAndLeaveOutTheUnknown() {
        val hypnogram = Hypnogram(startUnixS = 0, epochs = listOf(Awake, Light, Light, null, null, Light, Deep))
        assertEquals(
            listOf(
                StageRun(Awake, 0, 30),
                StageRun(Light, 30, 90),
                StageRun(Light, 150, 180),
                StageRun(Deep, 180, 210),
            ),
            hypnogram.runs(),
        )
        assertEquals(210, hypnogram.durationS)
        assertEquals(emptyList(), Hypnogram(0, emptyList()).runs())
    }

    @Test
    fun minutesCountHalfAMinutePerEpochAndSkipTheUnknown() {
        val minutes = StageMinutes.fromEpochs(listOf(Deep, Deep, Light, Rem, Awake, null))
        assertEquals(StageMinutes(deep = 1.0, light = 0.5, rem = 0.5, awake = 0.5, unknown = 0.5), minutes)
        assertEquals(false, minutes?.isComplete)
        assertEquals(true, StageMinutes.fromEpochs(listOf(Deep, Awake))?.isComplete)
        assertEquals(2.0, minutes?.asleep)
        assertEquals(40.0, minutes?.sharePct(Deep))
        assertNull(StageMinutes.fromEpochs(listOf(null, null)))
        assertNull(StageMinutes.fromEpochs(emptyList()))
    }

    @Test
    fun sharesOfTheTimeInBedAreTheFallback() {
        val shares = mapOf(Deep to 20.0, Light to 50.0, Rem to 20.0, Awake to 10.0)
        assertEquals(StageMinutes(96.0, 240.0, 96.0, 48.0), StageMinutes.fromShares(shares, inBedHours = 8.0))
        assertNull(StageMinutes.fromShares(shares - Rem, inBedHours = 8.0), "a missing stage is not zero")
        assertNull(StageMinutes.fromShares(shares, inBedHours = null))
    }

    @Test
    fun timeInBedMatchesBedtimeAndWakeTime() {
        val night = night(LocalDate(2026, 3, 2)) // 7.0 h, already rounded upstream
        assertEquals(422.0, night.copy(startUnixS = 1000, endUnixS = 1000 + 422 * 60).inBedMin)
        assertEquals(420.0, night.inBedMin)
        assertEquals(420.0, night.copy(startUnixS = 1000, endUnixS = 1000).inBedMin)
        assertNull(night.copy(inBedHours = null).inBedMin)
    }

    @Test
    fun theWindowEndsTodayAndKeepsMissingNightsAsGaps() {
        val today = LocalDate(2026, 3, 2)
        val nights = listOf("2026-02-20", "2026-02-28", "2026-03-01").map { night(LocalDate.parse(it)) }

        val window = nightWindow(nights, today, nights = 4)

        assertEquals(listOf("2026-02-27", "2026-02-28", "2026-03-01", "2026-03-02"), window.map { "${it.wakeDate}" })
        assertEquals(listOf(null, nights[1], nights[2], null), window.map { it.night })
    }

    private fun night(date: LocalDate) = Night(
        wakeDate = date, startUnixS = null, endUnixS = null, inBedHours = 7.0,
        asleepMin = null, efficiencyPct = null, restingHrBpm = null, hrvRmssdMs = null, spo2Percent = null,
    )
}
