package emirkuljanin.one.ring.core.platform

/**
 * Decides when a platform that can't block captures (iOS) must cover the whole app: while a
 * protected screen is shown, and the app is leaving the foreground or the screen is being captured.
 * Only the drawing of the cover is platform code. Main thread.
 */
internal class ScreenCover(private val setCovered: (Boolean) -> Unit) {
    private var holders = 0
    private var isCovered = false

    /** False from the moment the app starts leaving: iOS takes the app-switcher picture after that. */
    var isActive = true
        set(value) {
            field = value
            update()
        }

    /** The screen is being recorded, mirrored or shared. */
    var isCaptured = false
        set(value) {
            field = value
            update()
        }

    fun protect() {
        holders++
        update()
    }

    fun release() {
        holders--
        update()
    }

    private fun update() {
        val cover = holders > 0 && (!isActive || isCaptured)
        if (cover == isCovered) return
        isCovered = cover
        setCovered(cover)
    }
}
