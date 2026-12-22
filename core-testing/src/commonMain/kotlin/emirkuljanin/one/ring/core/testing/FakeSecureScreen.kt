package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.platform.SecureScreen

/** [SecureScreen] that records whether the screen is protected and how often a secret was copied. */
class FakeSecureScreen(var canCopy: Boolean = true) : SecureScreen {
    var isSecure = false
        private set
    var copies = 0
        private set

    override fun setSecure(on: Boolean) {
        isSecure = on
    }

    override fun copySecret(secret: String): Boolean {
        if (canCopy) copies++
        return canCopy
    }
}
