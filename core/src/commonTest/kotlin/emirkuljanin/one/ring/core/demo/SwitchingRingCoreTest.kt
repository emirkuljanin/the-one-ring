package emirkuljanin.one.ring.core.demo

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.testing.FakeConnectedRing
import emirkuljanin.one.ring.core.testing.FakeRingCore
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Clock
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
