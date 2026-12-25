package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.log.Log

/** [Log] that keeps every message with its tag. */
class FakeLog : Log {
    val messages = mutableListOf<Pair<String, String>>()

    override fun debug(tag: String, message: String) {
        messages += tag to message
    }
}
