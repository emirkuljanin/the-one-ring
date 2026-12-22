package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.StageMinutes
import emirkuljanin.one.ring.core.testing.FIXTURE_TODAY
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.minus
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the Rest card says. The numbers themselves are tested in `RestTest`. */
class RestCardTest {
    private val usualNight = Night(
        wakeDate = FIXTURE_TODAY, startUnixS = null, endUnixS = null, inBedHours = 8.5, asleepMin = 465.0,
        efficiencyPct = 90.0, restingHrBpm = null, hrvRmssdMs = null, spo2Percent = null,
        stageMinutes = StageMinutes(deep = 50.0, light = 305.0, rem = 110.0, awake = 30.0),
    )

    private fun nights(newest: Night, earlier: Int = 14) =
        (earlier downTo 1).map { usualNight.copy(wakeDate = FIXTURE_TODAY.minus(DatePeriod(days = it))) } + newest

    private fun card(newest: Night, earlier: Int = 14, isNewest: Boolean = true) =
        restCard(nights(newest, earlier), sleepNeedHours = 7.75, night = null, isNewest = isNewest)

    @Test
    fun whatMovedItIsInMinutesAndPercent() {
        val card = card(
            usualNight.copy(
                asleepMin = 380.0,
                efficiencyPct = 87.0,
                stageMinutes = StageMinutes(deep = 70.0, light = 265.0, rem = 45.0, awake = 57.0),
            ),
        )
        assertEquals("Rest", card.title)
        assertEquals(
            "How good your sleep was, out of 100. With enough sleep and everything else at your usual it's 85",
            card.explanation,
        )
        assertEquals("64", card.score)
        assertEquals(
            listOf(
                Mover("REM sleep", "45 min, −1 h 5 min vs usual", "−15"),
                Mover("Time asleep", "6 h 20 min of 7 h 45 min needed", "−7"),
                Mover("Deep sleep", "1 h 10 min, +20 min vs usual", "+5"),
                Mover("Efficiency", "87 %, −3 % vs usual", "−4"),
            ),
            card.movers,
        )
    }

    @Test
    fun onlyTheNewestNightWaitsForMore() {
        assertEquals("Not enough nights yet (3/5)", card(usualNight, earlier = 3).explanation)
        assertEquals("Not enough nights before it (3/5)", card(usualNight, earlier = 3, isNewest = false).explanation)
    }

    @Test
    fun theShortCardPointsToTheTab() {
        val short = card(usualNight.copy(efficiencyPct = 80.0), earlier = 5).short(tab = "Sleep")
        assertEquals(emptyList(), short.movers)
        assertEquals(
            listOf(
                "Low confidence: there were few nights or measurements to go by",
                "The Sleep tab says what moved it",
            ),
            short.notes,
        )
        // What was left out still shows.
        val withoutStages = card(usualNight.copy(asleepMin = 400.0, stageMinutes = null)).short(tab = "Sleep")
        assertEquals(
            listOf("Left out, for lack of data: Deep sleep, REM sleep", "The Sleep tab says what moved it"),
            withoutStages.notes,
        )
    }

    @Test
    fun theShortCardDoesNotPointToNothing() {
        assertEquals(listOf("Nothing moved it"), card(usualNight).short(tab = "Sleep").notes)
        val none = card(usualNight, earlier = 3)
        assertEquals(none, none.short(tab = "Sleep"))
    }
}
