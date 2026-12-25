package emirkuljanin.one.ring.core.security

import emirkuljanin.one.ring.core.PairResult
import emirkuljanin.one.ring.core.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class RedactTest {
    private val key = "0123456789abcdef0123456789abcdef"

    @Test
    fun keysNeverPrint() {
        assertEquals(REDACTED_KEY, redactKey(key))
        val printed = PairResult(serial = "FAKE00001234", keyHex = key, minted = true).toString()
        assertFalse(key in printed, printed)
        assertFalse("FAKE0000" in printed, printed)
    }

    @Test
    fun idsAndSerialsKeepOnlyTheirTail() {
        assertEquals("…44:55", redactId("00:11:22:33:44:55"))
        assertEquals("…1234", redactSerial("FAKE00001234"))
        assertEquals("…", redactSerial("123"))
        assertFalse("FAKE" in SyncResult("FAKE00001234", 1, 1, 1).toString())
    }

    @Test
    fun aFreeTextKeepsItsWordsButNothingWithADigit() {
        assertEquals("time_sync skipped: older firmware", redactText("time_sync skipped: older firmware"))
        assertEquals(
            "key #, ring # at #:#:#:#:#:#, got # [#, #]",
            redactText("key $key, ring FAKE00001234 at 00:11:22:33:44:55, got 0x2f [61, 36]"),
        )
        assertEquals("temperature #.#", redactText("temperature 36.5"))
        assertEquals(200, redactText("a".repeat(1000)).length)
    }
}
