package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.log.PhoneLog

/** [PhoneLog] that keeps every message with its tag. */
class FakePhoneLog : PhoneLog {
    val messages = mutableListOf<Pair<String, String>>()

    override fun write(tag: String, message: String) {
        messages += tag to message
    }
}
