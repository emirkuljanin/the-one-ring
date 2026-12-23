package emirkuljanin.one.ring.core.domain

import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.scoring.NoScore
import emirkuljanin.one.ring.core.domain.scoring.ScoreInput
import emirkuljanin.one.ring.core.domain.scoring.ScoreResult
import emirkuljanin.one.ring.core.domain.scoring.recharge
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The formula of docs/scores.md → Recharge, on made-up nights. */
class RechargeTest {
    private val today = LocalDate(2026, 12, 18)

    /** Every earlier night is the same, so one standard deviation is the minimum half-width of each metric. */
    private val usualNight = Night(
        wakeDate = today, startUnixS = null, endUnixS = null, inBedHours = 8.5, asleepMin = 480.0,
        efficiencyPct = null, restingHrBpm = 52.0, hrvRmssdMs = 48.0, spo2Percent = null,
        skinTemperatureC = 34.0, breathsPerMin = 14.0,
    )

    private fun history(nights: Int, night: Night = usualNight) =
        (nights downTo 1).map { night.copy(wakeDate = today.minus(DatePeriod(days = it))) }

    private fun score(night: Night, earlier: List<Night> = history(14), needHours: Double? = 8.0) =
        recharge(earlier + night, needHours)

    private fun ScoreResult.points(input: ScoreInput) = contributors.single { it.input == input }.points

    private fun assertPoints(expected: Double, actual: Double?) = assertEquals(expected, assertNotNull(actual), 0.001)

    @Test
    fun aUsualNight() {
        val score = score(usualNight)

        // 0.35 × 75 + 0.25 × 75 + 0.20 × 100 + 0.10 × 90 + 0.10 × 90
        assertEquals(83, score.value)
        assertEquals(83, score.usual)
        assertEquals(1.0, score.confidence)
        score.contributors.forEach { assertPoints(0.0, it.points) }
    }

    @Test
    fun aBadNightSaysWhatMovedIt() {
        // Each two standard deviations worse, and 6 of 8 hours asleep.
        val score = score(
            usualNight.copy(
                hrvRmssdMs = 42.0,
                restingHrBpm = 54.0,
                asleepMin = 360.0,
                skinTemperatureC = 34.2,
                breathsPerMin = 13.0,
            ),
        )

        assertPoints(-0.35 * 25, score.points(ScoreInput.Hrv))
        assertPoints(-0.25 * 25, score.points(ScoreInput.RestingHr))
        assertPoints(-0.20 * 25, score.points(ScoreInput.Asleep))
        assertPoints(-0.10 * 40, score.points(ScoreInput.SkinTemperature))
        assertPoints(-0.10 * 40, score.points(ScoreInput.BreathingRate))
        assertEquals(55, score.value)
        assertEquals(83, score.usual)
    }

    @Test
    fun theSpreadOfTheEarlierNightsIsTheScale() {
        // HRV 38 to 58 in steps of 5: median 48, MAD 5, so one standard deviation is 7.4 ms.
        val earlier = history(5).mapIndexed { i, night -> night.copy(hrvRmssdMs = 38.0 + 5 * i) }
        val score = score(usualNight.copy(hrvRmssdMs = 48 + 1.4826 * 5), earlier)
        assertPoints(0.35 * 12.5, score.points(ScoreInput.Hrv))
    }

    @Test
    fun extremeValuesStayWithinTheScale() {
        val best = score(usualNight.copy(hrvRmssdMs = 200.0, restingHrBpm = 30.0, asleepMin = 900.0))
        assertEquals(98, best.value)
        assertPoints(0.0, best.points(ScoreInput.Asleep))

        val worst = score(
            usualNight.copy(
                hrvRmssdMs = 1.0,
                restingHrBpm = 150.0,
                asleepMin = 0.0,
                skinTemperatureC = 20.0,
                breathsPerMin = 40.0,
            ),
        )
        assertEquals(0, worst.value)
    }

    @Test
    fun aBetterNightNeverScoresLower() {
        fun assertNeverFalls(scores: List<ScoreResult>) {
            val values = scores.map { assertNotNull(it.value) }
            assertEquals(values.sorted(), values)
            assertTrue(values.first() < values.last())
        }
        assertNeverFalls((20..90).map { score(usualNight.copy(hrvRmssdMs = it.toDouble())) })
        assertNeverFalls((80 downTo 35).map { score(usualNight.copy(restingHrBpm = it.toDouble())) })
        assertNeverFalls((0..700 step 10).map { score(usualNight.copy(asleepMin = it.toDouble())) })
    }

    @Test
    fun aMissingInputLeavesItsWeightToTheOthers() {
        val score = score(usualNight.copy(skinTemperatureC = null, breathsPerMin = null, asleepMin = null))

        assertEquals(75, score.value, "HRV and resting HR alone, not a zero for the rest")
        assertEquals(75, score.usual)
        assertNull(score.points(ScoreInput.Asleep))
        assertEquals(0.6, score.confidence, 0.001)

        // One standard deviation on 35 of 60.
        val better = score(
            usualNight.copy(hrvRmssdMs = 51.0, skinTemperatureC = null, breathsPerMin = null, asleepMin = null),
        )
        assertPoints(12.5 * 35 / 60, better.points(ScoreInput.Hrv))
    }

    @Test
    fun lessThanHalfOfTheInputsIsNoScore() {
        val score = score(usualNight.copy(hrvRmssdMs = null, asleepMin = null))
        assertNull(score.value)
        assertNull(score.usual)
        assertEquals(0.0, score.confidence)
        assertEquals(52.0, score.contributors.single { it.input == ScoreInput.RestingHr }.value)
        score.contributors.forEach { assertNull(it.points) }
        assertEquals(NoScore.TooLittleMeasured, score.noScore)
    }

    @Test
    fun theReasonCountsTheNightsThatAreReallyMissing() {
        // No resting HR. Time asleep and breathing are there, the temperature comes next, but only HRV is enough.
        fun why(hrvNights: Int, temperatureNights: Int): NoScore? {
            val earlier = history(10).mapIndexed { i, night ->
                night.copy(
                    restingHrBpm = null,
                    hrvRmssdMs = night.hrvRmssdMs.takeIf { i >= 10 - hrvNights },
                    skinTemperatureC = night.skinTemperatureC.takeIf { i >= 10 - temperatureNights },
                )
            }
            return score(usualNight.copy(restingHrBpm = null), earlier).noScore
        }
        assertEquals(NoScore.TooFewEarlier(1), why(hrvNights = 1, temperatureNights = 4))
        assertEquals(NoScore.TooFewEarlier(2), why(hrvNights = 2, temperatureNights = 5))
        assertNull(why(hrvNights = 5, temperatureNights = 8))
    }

    @Test
    fun itStartsWithTheFifthEarlierNightAtLowConfidence() {
        assertNull(score(usualNight, history(4)).value)
        assertEquals(NoScore.TooFewEarlier(4), score(usualNight, history(4)).noScore)
        assertEquals(NoScore.TooFewEarlier(0), recharge(listOf(usualNight), 8.0).noScore)
        assertNull(recharge(emptyList(), null).value)

        val first = score(usualNight, history(5))
        assertEquals(83, first.value)
        assertEquals(5 / 14.0, first.confidence, 0.001)
        assertTrue(first.isLowConfidence)
        assertFalse(score(usualNight, history(9)).isLowConfidence)
    }

    @Test
    fun theInputWithTheFewestNightsLimitsTheConfidence() {
        val earlier = history(14).mapIndexed { i, night -> if (i < 7) night.copy(skinTemperatureC = null) else night }
        assertEquals(0.5, score(usualNight, earlier).confidence, 0.001)

        // Four values are no baseline: the temperature is left out, and no longer limits it.
        val tooFew = history(14).mapIndexed { i, night -> if (i < 10) night.copy(skinTemperatureC = null) else night }
        val score = score(usualNight, tooFew)
        assertNull(score.points(ScoreInput.SkinTemperature))
        assertEquals(0.9, score.confidence, 0.001)
    }

    @Test
    fun theSleepNeedIsTheTarget() {
        val sixHours = usualNight.copy(asleepMin = 360.0)
        assertPoints(-0.20 * 20, score(sixHours, needHours = 7.5).points(ScoreInput.Asleep))
        assertPoints(-0.20 * 25, score(sixHours, needHours = null).points(ScoreInput.Asleep))
    }
}
