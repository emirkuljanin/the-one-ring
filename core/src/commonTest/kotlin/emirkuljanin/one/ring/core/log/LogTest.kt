package emirkuljanin.one.ring.core.log

import emirkuljanin.one.ring.core.testing.FakeLog
import kotlin.test.Test
import kotlin.test.assertEquals

class LogTest {
    private val phoneLog = FakeLog()

    @Test
    fun debugBuildsLogWithoutTheNumbers() {
        appLog(phoneLog, isDebug = true).debug("sync", "heart rate 61")

        assertEquals(listOf("OneRing.sync" to "heart rate #"), phoneLog.messages.toList())
    }

    @Test
    fun releaseBuildsLogNothing() {
        appLog(phoneLog, isDebug = false).debug("sync", "anything")

        assertEquals(emptyList(), phoneLog.messages.toList())
    }
}
