package emirkuljanin.one.ring.core.log

/** Logcat. */
class AndroidLog : PhoneLog {
    override fun write(tag: String, message: String) {
        android.util.Log.d(tag, message)
    }
}
