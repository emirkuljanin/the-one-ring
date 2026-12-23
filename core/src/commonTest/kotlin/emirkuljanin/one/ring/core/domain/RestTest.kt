package emirkuljanin.one.ring.core.domain

import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.StageMinutes
import emirkuljanin.one.ring.core.domain.scoring.NoScore
import emirkuljanin.one.ring.core.domain.scoring.ScoreInput
import emirkuljanin.one.ring.core.domain.scoring.ScoreResult
import emirkuljanin.one.ring.core.domain.scoring.rest
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The formula of docs/scores.md → Rest, on made-up nights. What it shares with Recharge is in `RechargeTest`. */
class RestTest {
    private val today = LocalDate(2026, 12, 18)

    /** Every earlier night is the same, so one standard deviation is 2 % of efficiency, and 10 min of deep or REM. */
    private val usualNight = Night(
        wakeDate = today, startUnixS = null, endUnixS = null, inBedHours = 8.5, asleepMin = 480.0,
        efficiencyPct = 90.0, restingHrBpm = null, hrvRmssdMs = null, spo2Percent = null,
        stageMinutes = StageMinutes(deep = 80.0, light = 290.0, rem = 110.0, awake = 30.0),
    )

    private fun night(asleep: Double = 480.0, efficiency: Double = 90.0, deep: Double = 80.0, rem: Double = 110.0) =
        usualNight.copy(
            asleepMin = asleep,
            efficiencyPct = efficiency,
            stageMinutes = StageMinutes(deep, light = 290.0, rem = rem, awake = 30.0),
        )

    private fun history(nights: Int, night: Night = usualNight) =
        (nights downTo 1).map { night.copy(wakeDate = today.minus(DatePeriod(days = it))) }

    private fun score(night: Night, earlier: List<Night> = history(14)) = rest(earlier + night, 8.0)

    private fun ScoreResult.points(input: ScoreInput) = contributors.single { it.input == input }.points

    private fun assertPoints(expected: Double, actual: Double?) = assertEquals(expected, assertNotNull(actual), 0.001)

    @Test
    fun aUsualNight() {
        val score = score(usualNight)

        // 0.40 × 100 + 3 × 0.20 × 75
        assertEquals(85, score.value)
        assertEquals(85, score.usual)
        assertEquals(1.0, score.confidence)
        score.contributors.forEach { assertPoints(0.0, it.points) }
    }

    @Test
    fun aBadNightSaysWhatMovedIt() {
        // 6 of 8 hours, and two, one and three standard deviations below the usual.
        val score = score(night(asleep = 360.0, efficiency = 86.0, deep = 70.0, rem = 80.0))

        assertPoints(-0.40 * 25, score.points(ScoreInput.Asleep))
        assertPoints(-0.20 * 25, score.points(ScoreInput.Efficiency))
        assertPoints(-0.20 * 12.5, score.points(ScoreInput.DeepSleep))
        assertPoints(-0.20 * 37.5, score.points(ScoreInput.RemSleep))
        assertEquals(60, score.value)
        assertEquals(85, score.usual)
    }

    @Test
    fun extremeValuesStayWithinTheScale() {
        val best = score(night(asleep = 900.0, efficiency = 100.0, deep = 300.0, rem = 300.0))
        assertEquals(100, best.value)
        assertEquals(0, score(night(asleep = 0.0, efficiency = 0.0, deep = 0.0, rem = 0.0)).value)
    }

    @Test
    fun aBetterNightNeverScoresLower() {
        fun assertNeverFalls(scores: List<ScoreResult>) {
            val values = scores.map { assertNotNull(it.value) }
            assertEquals(values.sorted(), values)
            assertTrue(values.first() < values.last())
        }
        assertNeverFalls((0..700 step 10).map { score(night(asleep = it.toDouble())) })
        assertNeverFalls((60..100).map { score(night(efficiency = it.toDouble())) })
        assertNeverFalls((0..200 step 5).map { score(night(deep = it.toDouble())) })
        assertNeverFalls((0..200 step 5).map { score(night(rem = it.toDouble())) })
    }

    @Test
    fun withoutStagesTheRestStillCounts() {
        val score = score(usualNight.copy(stageMinutes = null))
        // (40 × 100 + 20 × 75) / 60
        assertEquals(92, score.value)
        assertEquals(92, score.usual)
        assertEquals(0.6, score.confidence, 0.001)
        assertNull(score.points(ScoreInput.DeepSleep))
    }

    @Test
    fun aPartlyStagedNightHasNoScore() {
        // Upstream gives no total and no efficiency then, and the stage minutes are too low to compare.
        val partly = usualNight.copy(
            asleepMin = null,
            efficiencyPct = null,
            stageMinutes = StageMinutes(deep = 40.0, light = 200.0, rem = 60.0, awake = 20.0, unknown = 60.0),
        )
        assertNull(partly.deepSleepMin)
        assertNull(partly.remSleepMin)
        val score = score(partly)
        assertNull(score.value)
        assertEquals(NoScore.TooLittleMeasured, score.noScore)
    }

    @Test
    fun enoughSleepAloneIsNoScore() {
        assertNull(score(usualNight, history(4)).value)
        assertEquals(NoScore.TooFewEarlier(4), score(usualNight, history(4)).noScore)
        assertEquals(85, score(usualNight, history(5)).value)
        assertNull(rest(emptyList(), null).value)
    }
}
