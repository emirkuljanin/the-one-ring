package emirkuljanin.one.ring.core.platform

/**
 * What the platform does while the auth key is visible (ring-safety skill → Key lifecycle).
 * Android needs the Activity's window for it, so the implementation is in `:androidApp`.
 */
interface SecureScreen {
    /** Blocks screenshots, screen recording and the app-switcher preview while [on]. Main thread. */
    fun setSecure(on: Boolean)

    /** Copies [secret], marked as sensitive so the phone doesn't preview it. False if it couldn't. */
    fun copySecret(secret: String): Boolean
}

/**
 * The default where no platform implementation is wired: iOS for now, and previews. The key can
 * still be shown and written down, but nothing blocks screenshots and there's no Copy.
 */
class UnavailableSecureScreen : SecureScreen {
    override fun setSecure(on: Boolean) = Unit

    override fun copySecret(secret: String): Boolean = false
}
