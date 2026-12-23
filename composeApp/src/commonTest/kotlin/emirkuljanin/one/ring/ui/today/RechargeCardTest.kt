package emirkuljanin.one.ring.ui.today

import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.testing.FIXTURE_TODAY
import emirkuljanin.one.ring.ui.components.Mover
import emirkuljanin.one.ring.ui.components.ScoreCard
import emirkuljanin.one.ring.ui.components.english
import emirkuljanin.one.ring.ui.text.english
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.minus
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the Recharge card says. The numbers themselves are tested in `RechargeTest`. */
class RechargeCardTest {
    private val usualNight = Night(
        wakeDate = FIXTURE_TODAY, startUnixS = null, endUnixS = null, inBedHours = 8.5, asleepMin = 480.0,
        efficiencyPct = null, restingHrBpm = 52.0, hrvRmssdMs = 48.0, spo2Percent = null,
        skinTemperatureC = 33.9, breathsPerMin = 14.0,
    )

    private fun card(night: Night, earlierNights: Int = 14, earlier: Night = usualNight): ScoreCard {
        val nights = (earlierNights downTo 1).map {
            earlier.copy(wakeDate = FIXTURE_TODAY.minus(DatePeriod(days = it)))
        }
        return Summary(nights + night, generatedAt = null, sleepNeedHours = 7.75).rechargeCard(night, FIXTURE_TODAY)
    }

    @Test
    fun whatMovedItIsSortedBySize() {
        val card = card(
            usualNight.copy(
                hrvRmssdMs = 42.0,
                restingHrBpm = 51.0,
                asleepMin = 380.0,
                skinTemperatureC = 34.2,
                breathsPerMin = 14.4,
            ),
        )

        assertEquals("Last night", card.date?.english())
        assertEquals("66", card.score.english())
        assertEquals(
            "How recovered you are, out of 100. With enough sleep and everything else at your usual it's 83",
            card.explanation.english(),
        )
        assertEquals(
            listOf(
                Triple("HRV", "42 ms, −6 ms vs usual", "−9"),
                Triple("Skin temperature", "+0.3 °C vs usual", "−6"),
                Triple("Time asleep", "6 h 20 min of 7 h 45 min needed", "−4"),
                Triple("Resting HR", "51 bpm, −1 bpm vs usual", "+3"),
                Triple("Breathing rate", "14.4 a minute, +0.4 a minute vs usual", "−2"),
            ),
            card.movers.map { it.english() },
        )
        assertEquals(emptyList(), card.notes)
    }

    @Test
    fun aUsualNightSaysThatNothingMovedIt() {
        val card = card(usualNight)
        assertEquals("83", card.score.english())
        assertEquals(emptyList(), card.movers)
        assertEquals(listOf("Nothing moved it"), card.notes.map { it.english() })
    }

    @Test
    fun smallChangesThatAddUpAreNotDenied() {
        val card = card(usualNight.copy(asleepMin = 455.0, breathsPerMin = 14.1))
        assertEquals("82", card.score.english())
        assertEquals(emptyList(), card.movers)
        assertEquals(listOf("Only small changes, each less than a point"), card.notes.map { it.english() })
    }

    @Test
    fun halfATenthOfADegreeReadsTheSameUpAndDown() {
        // Seven nights each at 33.0 and 33.1: the usual is 33.05.
        fun mover(tonight: Double): Triple<String, String, String> {
            val nights = (14 downTo 1).map {
                usualNight.copy(
                    wakeDate = FIXTURE_TODAY.minus(DatePeriod(days = it)),
                    skinTemperatureC = if (it % 2 == 0) 33.0 else 33.1,
                )
            }
            val newest = usualNight.copy(skinTemperatureC = tonight)
            return Summary(
                nights + newest,
                generatedAt = null,
            ).rechargeCard(newest, FIXTURE_TODAY).movers.single().english()
        }
        assertEquals(Triple("Skin temperature", "−0.1 °C vs usual", "−1"), mover(33.0))
        assertEquals(Triple("Skin temperature", "+0.1 °C vs usual", "−1"), mover(33.1))
    }

    @Test
    fun usuallySleepingTooLittleIsNotCalledUsual() {
        // 360 of 420 minutes, every night: below the 83, and the card must not promise that to a usual night.
        val sixHours = usualNight.copy(asleepMin = 360.0)
        val nights = (14 downTo 0).map { sixHours.copy(wakeDate = FIXTURE_TODAY.minus(DatePeriod(days = it))) }
        val card = Summary(nights, generatedAt = null, sleepNeedHours = 7.0).rechargeCard(sixHours, FIXTURE_TODAY)
        assertEquals("80", card.score.english())
        assertEquals(
            listOf(Triple("Time asleep", "6 h 0 min of 7 h 0 min needed", "−3")),
            card.movers.map {
                it.english()
            },
        )
        assertEquals(
            "How recovered you are, out of 100. With enough sleep and everything else at your usual it's 83",
            card.explanation.english(),
        )
        assertEquals(
            "How recovered you are, out of 100. With everything at your usual it's 79",
            card(usualNight.copy(asleepMin = null)).explanation.english(),
        )
    }

    @Test
    fun missingValuesAndFewNightsAreNamed() {
        val card = card(usualNight.copy(hrvRmssdMs = 51.0, skinTemperatureC = null), earlierNights = 5)
        assertEquals(
            listOf(
                "Left out, for lack of data: Skin temperature",
                "Low confidence: there were few nights or measurements to go by",
            ),
            card.notes.map { it.english() },
        )
    }

    @Test
    fun noScoreSaysWhy() {
        assertEquals(
            listOf("Recharge", "Last night", "—", "Not enough nights yet (3/5)"),
            card(usualNight, 3).english(),
        )

        val hardlyWorn = usualNight.copy(hrvRmssdMs = null, asleepMin = null)
        assertEquals(
            listOf("Recharge", "Last night", "—", "Too little was measured that night"),
            card(hardlyWorn, 3).english(),
        )
        assertEquals("Too little was measured that night", card(hardlyWorn).explanation.english())
    }

    @Test
    fun anOlderNightIsNamed() {
        val yesterday = usualNight.copy(wakeDate = FIXTURE_TODAY.minus(DatePeriod(days = 1)))
        assertEquals("Night to Thu 17 Dec", card(yesterday, earlierNights = 0).date?.english())
    }
}
