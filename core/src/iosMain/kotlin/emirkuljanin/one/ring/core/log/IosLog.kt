package emirkuljanin.one.ring.core.log

import platform.Foundation.NSLog

/** The device's console, readable from a computer. */
class IosLog : Log {
    // The text is NSLog's format, so a "%" in it must not count as a placeholder.
    override fun debug(tag: String, message: String) = NSLog("$tag: $message".replace("%", "%%"))
}
