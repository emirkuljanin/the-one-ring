package emirkuljanin.one.ring.android

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import android.view.WindowManager
import emirkuljanin.one.ring.core.platform.SecureScreen
import java.lang.ref.WeakReference

/**
 * [SecureScreen] on Android. The flag belongs to a window, so [MainActivity] attaches itself, and a
 * recreated Activity (rotation) gets the current state right away.
 */
class AndroidSecureScreen(private val context: Context) : SecureScreen {
    private var activity = WeakReference<Activity>(null)
    private var holders = 0

    fun attach(newActivity: Activity) {
        activity = WeakReference(newActivity)
        apply()
    }

    override fun protect() {
        holders++
        apply()
    }

    override fun release() {
        holders--
        apply()
    }

    private fun apply() {
        val window = activity.get()?.window ?: return
        if (holders > 0) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    /** Marked as sensitive, so Android 13+ hides it in the clipboard preview. */
    override fun copySecret(secret: String): Boolean {
        val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return false
        val clip = ClipData.newPlainText("Ring key", secret).apply {
            description.extras = PersistableBundle().apply { putBoolean(SENSITIVE, true) }
        }
        clipboard.setPrimaryClip(clip)
        return true
    }

    private companion object {
        /** `ClipDescription.EXTRA_IS_SENSITIVE`, spelled out because it's API 33+. Older versions ignore it. */
        const val SENSITIVE = "android.content.extra.IS_SENSITIVE"
    }
}
