package emirkuljanin.one.ring.android

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.platform.FileExporter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.lang.ref.WeakReference

/**
 * [FileExporter] with Android's "create document" screen, so no storage permission is needed.
 *
 * App-scoped, and attached by [MainActivity] like [AndroidBlePermissions]: after a rotation the new
 * Activity delivers the answer. The caller makes one request at a time (`DefaultDataExporter`).
 */
class AndroidFileExporter(
    context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : FileExporter {
    private val resolver = context.contentResolver
    private var launcher: ActivityResultLauncher<String>? = null
    private var activity = WeakReference<ComponentActivity>(null)
    private var pending: CompletableDeferred<Uri?>? = null

    /** Call from `onCreate`, before the Activity is started (an ActivityResult rule). */
    fun attach(activity: ComponentActivity) {
        this.activity = WeakReference(activity)
        launcher = activity.registerForActivityResult(ActivityResultContracts.CreateDocument(MIME_TYPE)) { target ->
            val waiting = pending
            when {
                waiting != null -> waiting.complete(target)

                // The app was killed while the user picked a place, so the request is gone. Android already
                // made the file: an empty one must not pass for an export.
                target != null -> activity.lifecycleScope.launch(io) { if (isEmpty(target)) delete(target) }
            }
        }
        activity.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    // Only forget it if a newer Activity hasn't attached in the meantime (rotation).
                    if (this@AndroidFileExporter.activity.get() === activity) launcher = null
                }
            },
        )
    }

    override suspend fun save(path: String): Boolean {
        val source = File(path)
        val target = askForPlace(source.name) ?: return false
        withContext(io) { copy(source, target) }
        return true
    }

    private suspend fun askForPlace(name: String): Uri? = withContext(Dispatchers.Main) {
        val answer = CompletableDeferred<Uri?>()
        pending = answer
        try {
            launcher?.launch(name) ?: return@withContext null
            answer.await()
        } catch (_: ActivityNotFoundException) {
            throw RingError.Failed("this phone has no app to pick a place with")
        } finally {
            pending = null
        }
    }

    @Suppress("TooGenericExceptionCaught") // the target belongs to another app, which can throw anything
    private fun copy(source: File, target: Uri) {
        var isStarted = false
        try {
            // The source first: opening the target already empties it.
            source.inputStream().use { input -> write(input, target) { isStarted = true } }
        } catch (_: Exception) {
            // Half a database looks like a real export. A file that was never opened may be an older, good one.
            if (isStarted || isEmpty(target)) delete(target)
            throw RingError.Failed("the file couldn't be written. Check the free space or pick another place")
        }
    }

    /** "wt" also empties a file the user chose to replace; "w" alone may leave its old end in place. */
    @SuppressLint("Recycle") // `use` closes it: Lint doesn't follow it on a nullable result
    private fun write(input: InputStream, target: Uri, onStart: () -> Unit) =
        resolver.openOutputStream(target, "wt").use { output ->
            if (output == null) throw IOException("no stream")
            onStart()
            input.copyTo(output)
        }

    @Suppress("TooGenericExceptionCaught") // see copy()
    @SuppressLint("Recycle") // as in write()
    private fun isEmpty(target: Uri): Boolean = try {
        resolver.openAssetFileDescriptor(target, "r")?.use { it.length } == 0L
    } catch (_: Exception) {
        false
    }

    @Suppress("TooGenericExceptionCaught") // see copy(). Not every app supports deleting
    private fun delete(target: Uri) {
        try {
            DocumentsContract.deleteDocument(resolver, target)
        } catch (_: Exception) {
            // Nothing more to try.
        }
    }

    private companion object {
        const val MIME_TYPE = "application/vnd.sqlite3"
    }
}
