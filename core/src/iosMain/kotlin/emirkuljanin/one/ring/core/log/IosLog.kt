package emirkuljanin.one.ring.core.log

import platform.Foundation.NSLog

/** The device's console. Only the simulator build is a debug build, so the installed iPhone app never gets here. */
class IosLog : PhoneLog {
    // The text is NSLog's format, so a "%" in it must not count as a placeholder.
    override fun write(tag: String, message: String) = NSLog("$tag: $message".replace("%", "%%"))
}
