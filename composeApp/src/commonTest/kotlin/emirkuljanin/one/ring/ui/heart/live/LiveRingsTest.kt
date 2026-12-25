package emirkuljanin.one.ring.ui.heart.live

import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class LiveRingsTest {
    /** Four beats in each five seconds, all with the same interval. Null: none at all. */
    private fun rings(vararg intervalsMs: Int?) = intervalsMs.toList().flatMapIndexed { index, ms ->
        if (ms == null) emptyList() else (0..3).map { LiveBeat((index * 5 + it).seconds, ms) }
    }.toRings()

    @Test
    fun theyFollowThePulseOfTheirFiveSeconds() {
        assertEquals(listOf(0f, 1f, 0.5f), rings(1000, 750, 60_000 / 70).map { (it!! * 100).roundToInt() / 100f })
        val steady = rings(1000, 60_000 / 61).filterNotNull()
        assertTrue(steady.max() < 0.15f, "one bpm more looks like little: $steady")
        assertEquals(emptyList(), emptyList<LiveBeat>().toRings())
    }

    @Test
    fun aTimeWithTooFewBeatsIsLeftOut() {
        assertEquals(listOf(0f, null, null, 1f), rings(null, 1000, null, null, 750, null), "no rings before or after")

        val single = LiveBeat(6.seconds, 300) // alone, one odd interval would be the fastest pulse of all
        val beats = listOf(0, 1).map { LiveBeat(it.seconds, 1000) }
        assertEquals(listOf<Float?>(0f), (beats + single).toRings())
        assertEquals(emptyList(), listOf(single).toRings())
    }

    @Test
    fun aPulseIsLostAfterFiveSecondsWithoutABeat() {
        val beats = listOf(1, 2, 7, 13, 14).map { LiveBeat(it.seconds, 1000) }
        assertFalse(beats.isPulseLost(19.seconds))
        assertTrue(beats.isPulseLost(19.seconds + 1.milliseconds))
        assertFalse(emptyList<LiveBeat>().isPulseLost(30.seconds), "not found yet")

        assertEquals(listOf(13.seconds, 14.seconds), beats.sinceLastGap().map { it.at })
        assertEquals(beats.take(3), beats.take(3).sinceLastGap(), "five seconds are no gap yet")
        assertEquals(emptyList(), emptyList<LiveBeat>().sinceLastGap())
    }

    @Test
    fun theCountdownNeverGoesBelowZero() {
        assertEquals(
            listOf(60, 60, 59, 1, 0, 0),
            listOf(0, 500, 1000, 59_500, 60_000, 63_000).map { secondsLeft(it.milliseconds) },
        )
    }
}
