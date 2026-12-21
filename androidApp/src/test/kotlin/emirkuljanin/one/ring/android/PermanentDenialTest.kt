package emirkuljanin.one.ring.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When a Bluetooth permission denial can only be fixed in the system settings. Plain JVM. */
class PermanentDenialTest {
    @Test
    fun aFirstDenialCanBeAskedAgain() {
        // Never asked before: the rationale flag is false before, and true after a plain denial.
        assertFalse(isPermanentDenial(rationaleBefore = false, rationaleAfter = true, requestedBefore = false))
    }

    @Test
    fun dontAskAgainIsPermanent() {
        // Asked before and denied once (rationale true), now denied again: the flag drops to false.
        assertTrue(isPermanentDenial(rationaleBefore = true, rationaleAfter = false, requestedBefore = true))
    }

    @Test
    fun aLaterAttemptOnAPermanentDenialStaysPermanent() {
        // The system denies at once without a dialog: false before and after, but we asked before.
        assertTrue(isPermanentDenial(rationaleBefore = false, rationaleAfter = false, requestedBefore = true))
    }

    @Test
    fun aDismissedFirstDialogCanBeAskedAgain() {
        // Never asked before, dialog dismissed: false before and after, but it isn't permanent.
        assertFalse(isPermanentDenial(rationaleBefore = false, rationaleAfter = false, requestedBefore = false))
    }

    @Test
    fun aDialogDismissedAgainLooksPermanent() {
        // Known limit: Android reports the same as a permanent denial. Settings still fix it, and the
        // flags are cleared once granted, so this never sticks after a grant and a later revoke.
        assertTrue(isPermanentDenial(rationaleBefore = false, rationaleAfter = false, requestedBefore = true))
    }
}
