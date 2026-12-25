package emirkuljanin.one.ring.core.domain.trends

import emirkuljanin.one.ring.core.HeartBeat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LivePulseTest {
    private fun beats(vararg intervalsMs: Int) = intervalsMs.map(::HeartBeat)

    @Test
    fun fourBeatsAreTooFew() {
        assertNull(beats(800, 800, 800, 800).pulseNow())
        assertNull(beats(800, 800, 800, 800).livePulse())
        assertNull(emptyList<HeartBeat>().livePulse())
    }

    @Test
    fun thePulseNowIsOverTheLastFiveBeats() {
        assertEquals(75, beats(1000, 1000, 800, 800, 800, 800, 800).pulseNow())
    }

    /** One short interval doesn't make a highest pulse of 100. */
    @Test
    fun lowestAndHighestAreOverFiveBeatsInARow() {
        val pulse = beats(1000, 1000, 1000, 1000, 1000, 600, 1000, 1000, 1000, 1000)
        assertEquals(LivePulse(average = 63, lowest = 60, highest = 65), pulse.livePulse())
    }

    /** Ten beats in 7.5 seconds are 80 a minute. The average of the two paces would be 90. */
    @Test
    fun theAverageIsBeatsPerTime() {
        val pulse = beats(1000, 1000, 1000, 1000, 1000, 500, 500, 500, 500, 500)
        assertEquals(LivePulse(average = 80, lowest = 60, highest = 120), pulse.livePulse())
    }
}
