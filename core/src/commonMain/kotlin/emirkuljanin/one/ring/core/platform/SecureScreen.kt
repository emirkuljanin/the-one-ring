package emirkuljanin.one.ring.core.platform

/**
 * What the platform does while the auth key is visible (ring-safety skill → Key lifecycle).
 * Android needs the Activity's window for it, so the implementation is in `:androidApp`.
 */
interface SecureScreen {
    /**
     * Blocks screenshots, screen recording and the app-switcher preview until [release]. Calls are
     * counted: two protected screens overlap while one fades into the other. Main thread.
     */
    fun protect()

    fun release()

    /** Copies [secret], marked as sensitive so the phone doesn't preview it. False if it couldn't. */
    fun copySecret(secret: String): Boolean

    /** Empties the clipboard if it still holds what [copySecret] put there. Anything else stays. */
    fun clearCopiedSecret()
}

/**
 * The default where no platform implementation is wired: iOS for now, and previews. The key can
 * still be shown and written down, but nothing blocks screenshots and there's no Copy.
 */
class UnavailableSecureScreen : SecureScreen {
    override fun protect() = Unit

    override fun release() = Unit

    override fun copySecret(secret: String): Boolean = false

    override fun clearCopiedSecret() = Unit
}
