package emirkuljanin.one.ring.core.log

import emirkuljanin.one.ring.core.security.redactText

/** The phone's developer log (secrets-and-privacy skill → Logging). The app gets the one from [appLog]. */
interface Log {
    /** Must not throw or block for long: it's also called from Rust's threads. */
    fun debug(tag: String, message: String)
}

/** Logs nothing: release builds. */
object NoLog : Log {
    override fun debug(tag: String, message: String) = Unit
}

/** What the app logs to: only in debug builds, and never a key, a serial or a reading, whatever the message says. */
fun appLog(phoneLog: Log, isDebug: Boolean): Log = if (isDebug) RedactingLog(phoneLog) else NoLog

private class RedactingLog(private val phoneLog: Log) : Log {
    override fun debug(tag: String, message: String) = phoneLog.debug("$TAG_PREFIX$tag", redactText(message))
}

private const val TAG_PREFIX = "OneRing."
