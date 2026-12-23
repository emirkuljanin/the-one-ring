package emirkuljanin.one.ring.android

import android.app.Activity
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.view.WindowManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class AndroidSecureScreenTest {
    private val context = RuntimeEnvironment.getApplication()
    private val screen = AndroidSecureScreen(context)

    private val Activity.isSecure: Boolean
        get() = window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    @Test
    fun theProtectionFollowsTheKeyAndSurvivesRotation() {
        val first = Robolectric.buildActivity(Activity::class.java).create().get()
        screen.attach(first)
        assertFalse(first.isSecure)

        screen.protect("")
        screen.protect("")
        assertTrue(first.isSecure)

        val recreated = Robolectric.buildActivity(Activity::class.java).create().get()
        screen.attach(recreated)
        assertTrue("a rotated Activity is protected from the start", recreated.isSecure)

        screen.release()
        assertTrue("another protected screen is still shown", recreated.isSecure)
        screen.release()
        assertFalse(recreated.isSecure)
    }

    @Test
    fun aCopiedKeyIsMarkedSensitive() {
        assertTrue(screen.copySecret("0123456789abcdef0123456789abcdef"))

        val clip = context.getSystemService(ClipboardManager::class.java).primaryClipDescription
        assertTrue(clip?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true)
    }

    @Test
    fun onlyOurOwnCopyIsCleared() {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        screen.copySecret("0123456789abcdef0123456789abcdef")
        screen.clearCopiedSecret()
        assertFalse(clipboard.hasPrimaryClip())

        clipboard.setPrimaryClip(ClipData.newPlainText("note", "milk"))
        screen.clearCopiedSecret()
        assertTrue("something the user copied since stays", clipboard.hasPrimaryClip())
    }
}
