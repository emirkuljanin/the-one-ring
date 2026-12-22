package emirkuljanin.one.ring.core.demo

import emirkuljanin.one.ring.core.testing.FakeConnectedRing
import emirkuljanin.one.ring.core.testing.FakeRingCore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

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

        isDemo = false
        assertEquals("real", core.coreVersion())
        core.pair(FakeConnectedRing(), FakeRingCore.SYNTHETIC_KEY)

        assertEquals(listOf(1, 1), listOf(demo.pairCalls, real.pairCalls))
        assertEquals(listOf(1, 0), listOf(demo.mintCalls, real.mintCalls))
    }
}
