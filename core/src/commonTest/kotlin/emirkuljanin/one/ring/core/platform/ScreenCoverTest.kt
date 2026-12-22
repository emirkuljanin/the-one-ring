package emirkuljanin.one.ring.core.platform

import kotlin.test.Test
import kotlin.test.assertEquals

class ScreenCoverTest {
    private val changes = mutableListOf<Boolean>()
    private val cover = ScreenCover { changes += it }

    @Test
    fun withoutAKeyOnScreenTheAppIsNeverCovered() {
        cover.isActive = false
        cover.isCaptured = true

        assertEquals(emptyList(), changes)
    }

    @Test
    fun leavingTheAppCoversTheKeyUntilTheUserIsBack() {
        cover.protect()
        assertEquals(emptyList(), changes, "the user can read the key")

        cover.isActive = false
        assertEquals(listOf(true), changes)
        cover.isActive = true
        assertEquals(listOf(true, false), changes)
    }

    @Test
    fun aRecordingThatIsAlreadyRunningCoversTheKeyAtOnce() {
        cover.isCaptured = true
        cover.protect()

        assertEquals(listOf(true), changes)
    }

    @Test
    fun comingBackDuringARecordingKeepsTheCover() {
        cover.protect()
        cover.isCaptured = true
        cover.isActive = false
        cover.isActive = true
        assertEquals(listOf(true), changes)

        cover.isCaptured = false
        assertEquals(listOf(true, false), changes)
    }

    @Test
    fun theCoverStaysUntilTheLastProtectedScreenIsGone() {
        cover.isCaptured = true
        cover.protect()
        cover.protect()
        cover.release()
        assertEquals(listOf(true), changes, "two screens overlap while one fades into the other")

        cover.release()
        assertEquals(listOf(true, false), changes)
    }
}
