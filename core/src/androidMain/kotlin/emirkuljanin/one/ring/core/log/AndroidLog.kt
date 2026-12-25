package emirkuljanin.one.ring.core.log

/** Logcat. */
class AndroidLog : Log {
    override fun debug(tag: String, message: String) {
        android.util.Log.d(tag, message)
    }
}
