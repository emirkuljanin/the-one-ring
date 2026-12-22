package emirkuljanin.one.ring.ui.today

import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.testing.FIXTURE_TODAY
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.minus
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the Recharge card says. The numbers themselves are tested in `RechargeTest`. */
class RechargeMapperTest {
    private val usualNight = Night(
        wakeDate = FIXTURE_TODAY, startUnixS = null, endUnixS = null, inBedHours = 8.5, asleepMin = 480.0,
        efficiencyPct = null, restingHrBpm = 52.0, hrvRmssdMs = 48.0, spo2Percent = null,
        skinTemperatureC = 33.9, breathsPerMin = 14.0,
    )

    private fun card(night: Night, earlierNights: Int = 14, earlier: Night = usualNight): RechargeCard {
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

        assertEquals("Last night", card.night)
        assertEquals("66", card.score)
        assertEquals("How recovered you are, out of 100. With everything at your usual it's 83", card.explanation)
        assertEquals(
            listOf(
                Mover("HRV", "42 ms, −6 ms vs usual", "−9"),
                Mover("Skin temperature", "+0.3 °C vs usual", "−6"),
                Mover("Time asleep", "6 h 20 min of 7 h 45 min needed", "−4"),
                Mover("Resting HR", "51 bpm, −1 bpm vs usual", "+3"),
                Mover("Breathing rate", "14.4 a minute, +0.4 a minute vs usual", "−2"),
            ),
            card.movers,
        )
        assertEquals(emptyList(), card.notes)
    }

    @Test
    fun aUsualNightSaysThatNothingMovedIt() {
        val card = card(usualNight)
        assertEquals("83", card.score)
        assertEquals(emptyList(), card.movers)
        assertEquals(listOf("Nothing moved it: everything was close to your usual"), card.notes)
    }

    @Test
    fun missingValuesAndFewNightsAreNamed() {
        val card = card(usualNight.copy(hrvRmssdMs = 51.0, skinTemperatureC = null), earlierNights = 5)
        assertEquals(
            listOf(
                "Left out, for lack of data: Skin temperature",
                "Low confidence: it gets better with more nights and more measurements",
            ),
            card.notes,
        )
    }

    @Test
    fun noScoreSaysWhy() {
        assertEquals(RechargeCard("Last night", "—", "Not enough nights yet (3/5)"), card(usualNight, 3))

        val hardlyWorn = usualNight.copy(hrvRmssdMs = null, asleepMin = null)
        assertEquals(RechargeCard("Last night", "—", "Too little was measured that night"), card(hardlyWorn, 3))
        assertEquals("Too little was measured that night", card(hardlyWorn).explanation)
    }

    @Test
    fun anOlderNightIsNamed() {
        val yesterday = usualNight.copy(wakeDate = FIXTURE_TODAY.minus(DatePeriod(days = 1)))
        assertEquals("Night to Thu 17 Dec", card(yesterday, earlierNights = 0).night)
    }
}
