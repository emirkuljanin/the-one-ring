package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.platform.SecureScreen

/** [SecureScreen] that records whether the screen is protected and how often a secret was copied. */
class FakeSecureScreen(
    var canCopy: Boolean = true,
    override val blocksScreenshots: Boolean = true,
) : SecureScreen {
    private var holders = 0
    val isSecure: Boolean get() = holders > 0
    var copies = 0
        private set
    var clearedCopies = 0
        private set

    override fun protect(coverText: String) {
        holders++
    }

    override fun release() {
        holders--
    }

    override fun copySecret(secret: String): Boolean {
        if (canCopy) copies++
        return canCopy
    }

    override fun clearCopiedSecret() {
        clearedCopies++
    }
}
