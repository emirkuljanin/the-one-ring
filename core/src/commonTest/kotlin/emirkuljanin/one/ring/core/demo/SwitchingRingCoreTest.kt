package emirkuljanin.one.ring.core.demo

import emirkuljanin.one.ring.core.LiveReport
import emirkuljanin.one.ring.core.LiveSignal
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.domain.trends.livePulse
import emirkuljanin.one.ring.core.testing.FakeConnectedRing
import emirkuljanin.one.ring.core.testing.FakeRingCore
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime

class SwitchingRingCoreTest {
    @Test
    fun everyCallFollowsTheSwitchAtThatMoment() = runTest {
        val real = FakeRingCore(version = "real")
        val demo = FakeRingCore(version = "demo")
        var isDemo = true
        val core = SwitchingRingCore(real, demo) { isDemo }

        assertEquals("demo", core.coreVersion())
        core.pair(FakeConnectedRing(), FakeRingCore.SYNTHETIC_KEY)
        core.mintKeyHex()
        core.backupDatabase("ring.db", "copy.db")

        isDemo = false
        assertEquals("real", core.coreVersion())
        core.pair(FakeConnectedRing(), FakeRingCore.SYNTHETIC_KEY)

        assertEquals(listOf(1, 1), listOf(demo.pairCalls, real.pairCalls))
        assertEquals(listOf(1, 0), listOf(demo.mintCalls, real.mintCalls))
        assertEquals(listOf("ring.db" to "copy.db"), demo.backupCalls)
        assertEquals(emptyList(), real.backupCalls)
    }

    @Test
    fun aLiveMeasurementWithDemoDataNeverReachesTheRealCore() = runTest {
        val real = FakeRingCore()
        val demo = FakeRingCore()
        SwitchingRingCore(real, demo) { true }.measureLive(FakeConnectedRing(), "", untilStopped = {}, onSignal = {})
        assertEquals(listOf(1, 0), listOf(demo.liveCalls.size, real.liveCalls.size))
    }

    @OptIn(ExperimentalTime::class)
    @Test
    fun theMadeUpPulseBeatsForAMinuteOrUntilStopped() = runTest {
        val demo = DemoRingCore(FakeRingCore(), Clock.System, TimeZone.UTC)
        for ((stopAfter, seconds) in listOf(1.hours to 58..62, 20.seconds to 19..22)) {
            val signals = mutableListOf<LiveSignal>()
            val start = testScheduler.currentTime
            val report = demo.measureLive(DemoConnectedRing, "", { delay(stopAfter) }, signals::add)

            assertEquals(LiveReport(putBack = true), report)
            assertTrue((testScheduler.currentTime - start) / 1000 in seconds.first..seconds.last)
            assertEquals(LiveSignal.Started, signals.first())
            val pulse = signals.drop(1).map { (it as LiveSignal.Beat).beat }.livePulse()!!
            assertTrue(pulse.lowest >= 55 && pulse.highest <= 75, "$pulse")
        }
    }

    @OptIn(ExperimentalTime::class)
    @Test
    fun madeUpDataIsNeverExported() = runTest {
        val real = FakeRingCore()

        assertFailsWith<RingError.Failed> {
            DemoRingCore(real, Clock.System, TimeZone.UTC).backupDatabase("ring.db", "copy.db")
        }
        assertEquals(emptyList(), real.backupCalls)
    }
}
