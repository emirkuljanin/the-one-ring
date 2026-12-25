package emirkuljanin.one.ring.core.log

import emirkuljanin.one.ring.core.security.redactText

/** Where the app logs (secrets-and-privacy skill → Logging). `AppContainer` passes the one from [appLog]. */
interface Log {
    /** Must not throw or block for long: it's also called from Rust's threads. */
    fun debug(tag: String, message: String)
}

/** Logs nothing: release builds. */
object NoLog : Log {
    override fun debug(tag: String, message: String) = Unit
}

/**
 * The phone's own developer log, unredacted. It isn't a [Log] on purpose: only [appLog] writes to it, so nothing can
 * log to it directly by mistake.
 */
fun interface PhoneLog {
    /** Must not throw or block for long: it's also called from Rust's threads. */
    fun write(tag: String, message: String)
}

/** What the app logs to: only in debug builds, and every message goes through [redactText]. */
fun appLog(phoneLog: PhoneLog, isDebug: Boolean): Log = if (isDebug) RedactingLog(phoneLog) else NoLog

private class RedactingLog(private val phoneLog: PhoneLog) : Log {
    override fun debug(tag: String, message: String) = phoneLog.write("$TAG_PREFIX$tag", redactText(message))
}

private const val TAG_PREFIX = "OneRing."
