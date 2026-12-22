package emirkuljanin.one.ring.android

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import emirkuljanin.one.ring.core.RingError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class AndroidFileExporterTest {
    private val context = RuntimeEnvironment.getApplication()
    private val exporter = AndroidFileExporter(context, io = Dispatchers.Unconfined)
    private val source = File(context.cacheDir, "one-ring-2026-12-22.db").apply { writeText("synthetic") }
    private val target = Uri.parse("content://documents/document/1")

    private fun activity(): ComponentActivity {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java)
        exporter.attach(controller.get()) // before it starts, like MainActivity
        return controller.setup().get()
    }

    private fun save(): Deferred<Boolean> = CoroutineScope(Dispatchers.Unconfined).async {
        exporter.save(source.path)
    }.also { settle() }

    /** Runs what is waiting for the main thread. */
    private fun settle() = shadowOf(Looper.getMainLooper()).idle()

    private fun ComponentActivity.answer(uri: Uri?) {
        val request = shadowOf(this).nextStartedActivityForResult.intent
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, request.action)
        assertEquals("one-ring-2026-12-22.db", request.getStringExtra(Intent.EXTRA_TITLE))
        val code = if (uri == null) Activity.RESULT_CANCELED else Activity.RESULT_OK
        shadowOf(this).receiveResult(request, code, Intent().setData(uri))
        settle()
    }

    @Test
    fun copiesTheFileToThePickedPlace() {
        val written = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStream(target, written)
        val activity = activity()

        val saved = save()
        activity.answer(target)

        assertTrue(saved.getCompleted())
        assertEquals("synthetic", written.toString())
        assertTrue("the caller deletes the source", source.exists())
    }

    @Test
    fun cancellingSavesNothing() {
        val activity = activity()

        val saved = save()
        activity.answer(null)

        assertFalse(saved.getCompleted())
    }

    @Test
    fun aFullDiskIsAFailureNotACrash() {
        val full = object : OutputStream() {
            override fun write(b: Int) = throw IOException("no space")
        }
        shadowOf(context.contentResolver).registerOutputStream(target, full)
        val activity = activity()

        val saved = save()
        activity.answer(target)

        assertTrue(saved.getCompletionExceptionOrNull() is RingError.Failed)
    }

    @Test
    fun withoutAnActivityNothingIsAsked() {
        assertFalse(save().getCompleted())
    }
}
