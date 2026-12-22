// Objective-C categories can arrive as members or as extensions; the wildcards cover both.
@file:Suppress("ktlint:standard:no-wildcard-imports", "WildcardImport")

package emirkuljanin.one.ring.core.platform

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.*
import platform.UIKit.*

/**
 * [SecureScreen] on iOS. iOS has no public way to block a screenshot, so the key screens warn about
 * them ([blocksScreenshots]). What an app can do is cover itself, and [ScreenCover] says when.
 *
 * It finds the window itself, so unlike Android's it lives in `:core`. Create it once per app.
 */
class IosSecureScreen : SecureScreen {
    private val cover = ScreenCover { covered -> if (covered) showCover() else hideCover() }
    private var isObserving = false
    private var coverWindow: UIWindow? = null

    /** `changeCount` right after our copy. Any later copy, by any app, raises it. */
    private var copiedAt: Long? = null

    override val blocksScreenshots = false

    override fun protect() {
        observe()
        cover.protect()
    }

    override fun release() = cover.release()

    /** From the first protected screen on, for the life of the app: the state must be right for the next one. */
    private fun observe() {
        if (isObserving) return
        isObserving = true
        cover.isActive = UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive
        cover.isCaptured = UIScreen.mainScreen.captured
        onNotification(UIApplicationWillResignActiveNotification) { cover.isActive = false }
        onNotification(UIApplicationDidBecomeActiveNotification) {
            // First, because a recording may have started meanwhile: the cover must not lift for a moment.
            onCaptureChanged(UIScreen.mainScreen.captured)
            cover.isActive = true
        }
        onNotification(UIScreenCapturedDidChangeNotification) { onCaptureChanged(UIScreen.mainScreen.captured) }
    }

    /** Without a queue the block runs at once, on UIKit's main thread: before iOS takes its picture. */
    private fun onNotification(name: String?, action: () -> Unit) {
        NSNotificationCenter.defaultCenter.addObserverForName(name, `object` = null, queue = null) { _ -> action() }
    }

    /**
     * The keyboard is in a window above the cover, so a recording would show the keys being pressed.
     * It stays open when the user only leaves the app: a password manager may be about to fill the field.
     */
    @OptIn(ExperimentalForeignApi::class) // the selector is a C pointer
    private fun onCaptureChanged(isCaptured: Boolean) {
        cover.isCaptured = isCaptured
        if (!isCaptured || coverWindow == null) return
        UIApplication.sharedApplication
            .sendAction(NSSelectorFromString("resignFirstResponder"), to = null, from = null, forEvent = null)
    }

    /** A window of its own lies above everything the app shows, dialogs included. */
    private fun showCover() {
        val scenes = UIApplication.sharedApplication.connectedScenes
        val scene = scenes.firstNotNullOfOrNull { it as? UIWindowScene } ?: return
        val message = UILabel().apply {
            text = COVER_TEXT
            textColor = UIColor.whiteColor
            backgroundColor = UIColor.blackColor
            textAlignment = NSTextAlignmentCenter
            numberOfLines = 0
        }
        coverWindow = UIWindow(windowScene = scene).apply {
            rootViewController = UIViewController().apply { view = message }
            windowLevel = UIWindowLevelAlert + 1
            hidden = false
        }
    }

    private fun hideCover() {
        coverWindow?.hidden = true
        coverWindow = null
    }

    /** Stays on this phone (no Universal Clipboard), and iOS drops it by itself after a while. */
    override fun copySecret(secret: String): Boolean {
        val pasteboard = UIPasteboard.generalPasteboard
        pasteboard.setItems(
            listOf(mapOf<Any?, Any?>(PLAIN_TEXT to secret)),
            options = mapOf<Any?, Any?>(
                UIPasteboardOptionLocalOnly to true,
                UIPasteboardOptionExpirationDate to NSDate.dateWithTimeIntervalSinceNow(COPY_LIFETIME_S),
            ),
        )
        copiedAt = pasteboard.changeCount
        return true
    }

    /** Compares the count, because reading the clipboard would make iOS ask or announce a paste. */
    override fun clearCopiedSecret() {
        val pasteboard = UIPasteboard.generalPasteboard
        if (copiedAt == pasteboard.changeCount) pasteboard.items = emptyList<Map<Any?, Any?>>()
        copiedAt = null
    }

    private companion object {
        const val COVER_TEXT = "Hidden to protect your ring's key.\n" +
            "If you're recording or sharing the screen, stop that to see it."
        const val PLAIN_TEXT = "public.utf8-plain-text"
        const val COPY_LIFETIME_S = 600.0
    }
}
