package emirkuljanin.one.ring.core.platform

/**
 * What the platform does while the auth key is visible (ring-safety skill → Key lifecycle).
 * `AndroidSecureScreen` needs the Activity's window, so it's in `:androidApp`. `IosSecureScreen` is here in `:core`.
 */
interface SecureScreen {
    /** False where a screenshot can still catch the key: the key screens then warn about it. */
    val blocksScreenshots: Boolean

    /**
     * Hides the screen from recordings and the app switcher until [release], and from screenshots
     * where [blocksScreenshots]. Calls are counted: two protected screens overlap while one fades
     * into the other. Main thread.
     *
     * @param coverText what a phone that covers the screen itself (iOS) says instead, in the user's language
     */
    fun protect(coverText: String)

    fun release()

    /** Copies [secret], marked as sensitive so the phone doesn't preview it. False if it couldn't. */
    fun copySecret(secret: String): Boolean

    /** Empties the clipboard if it still holds what [copySecret] put there. Anything else stays. */
    fun clearCopiedSecret()
}

/**
 * The default where no platform implementation is wired, such as previews. The key can
 * still be shown and written down, but nothing blocks screenshots and there's no Copy.
 */
class UnavailableSecureScreen : SecureScreen {
    override val blocksScreenshots = false

    override fun protect(coverText: String) = Unit

    override fun release() = Unit

    override fun copySecret(secret: String): Boolean = false

    override fun clearCopiedSecret() = Unit
}
