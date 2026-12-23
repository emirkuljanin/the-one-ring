package emirkuljanin.one.ring.android

import android.app.Activity
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import emirkuljanin.one.ring.core.platform.SaveResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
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

    /** What the user picks: Android has already made it, empty, unless it's an older file to replace. */
    private val picked = File(context.cacheDir, "picked.db").apply { writeText("") }
    private val target = Uri.parse("content://$AUTHORITY/document/1")
    private val documents = Robolectric.setupContentProvider(OneDocument::class.java, AUTHORITY).also {
        it.file = picked
    }

    private fun activity(): ComponentActivity {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java)
        exporter.attach(controller.get()) // before it starts, like MainActivity
        return controller.setup().get()
    }

    private fun save(): Deferred<SaveResult> = CoroutineScope(Dispatchers.Unconfined).async {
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

    private fun assertNotWritten(saved: Deferred<SaveResult>) =
        assertEquals(SaveResult.NotWritten, saved.getCompleted())

    @Test
    fun copiesTheFileToThePickedPlace() {
        val activity = activity()

        val saved = save()
        activity.answer(target)

        assertEquals(SaveResult.Saved, saved.getCompleted())
        assertEquals("synthetic", picked.readText())
        assertEquals(0, documents.deletes)
        assertTrue("the caller deletes the source", source.exists())
    }

    @Test
    fun anOlderExportIsReplacedCompletely() {
        picked.writeText("an older and much longer export")
        val activity = activity()

        val saved = save()
        activity.answer(target)

        assertEquals(SaveResult.Saved, saved.getCompleted())
        assertEquals("synthetic", picked.readText())
    }

    @Test
    fun cancellingSavesNothing() {
        val activity = activity()

        val saved = save()
        activity.answer(null)

        assertEquals(SaveResult.Cancelled, saved.getCompleted())
    }

    @Test
    fun aHalfWrittenFileIsDeleted() {
        val full = object : OutputStream() {
            override fun write(b: Int) = throw IOException("no space")
        }
        shadowOf(context.contentResolver).registerOutputStream(target, full)
        picked.writeText("half")
        val activity = activity()

        val saved = save()
        activity.answer(target)

        assertNotWritten(saved)
        assertEquals(1, documents.deletes)
    }

    @Test
    fun anOlderExportSurvivesWhenThereIsNothingToWrite() {
        picked.writeText("older")
        val activity = activity()

        val saved = save()
        source.delete() // Android cleared the cache while the user picked a place
        activity.answer(target)

        assertNotWritten(saved)
        assertEquals("older", picked.readText())
        assertEquals(0, documents.deletes)
    }

    @Test
    fun aNewFileIsDeletedWhenThereIsNothingToWrite() {
        val activity = activity()

        val saved = save()
        source.delete()
        activity.answer(target)

        assertNotWritten(saved)
        assertEquals(1, documents.deletes)
    }

    /** As after the app was killed: the answer comes, but nobody waits for it any more. */
    @Test
    fun aLateAnswerDeletesOnlyAnEmptyFile() {
        val activity = activity()
        save().cancel()
        settle()
        activity.answer(target)
        assertEquals(1, documents.deletes)

        picked.writeText("older")
        save().cancel()
        settle()
        activity.answer(target)
        assertEquals("the older export stays", 1, documents.deletes)
    }

    @Test
    fun theAnswerArrivesAfterARotation() {
        AttachingActivity.exporter = exporter
        val controller = Robolectric.buildActivity(AttachingActivity::class.java).setup()
        val first = controller.get()
        val saved = save()
        val request = shadowOf(first).nextStartedActivityForResult

        controller.recreate()
        val second = controller.get()
        assertTrue(first !== second)
        second.activityResultRegistry.dispatchResult(request.requestCode, Activity.RESULT_OK, Intent().setData(target))
        settle()

        assertEquals(SaveResult.Saved, saved.getCompleted())
        assertEquals("synthetic", picked.readText())
        // The old Activity is gone by now, and must not have taken the new launcher with it.
        save()
        assertTrue(shadowOf(second).nextStartedActivityForResult != null)
    }

    @Test
    fun aPhoneWithoutAFilePickerIsAFailure() {
        activity()
        shadowOf(context).checkActivities(true)

        assertEquals(SaveResult.NoPicker, save().getCompleted())
    }

    @Test
    fun withoutAnActivityNothingIsAsked() {
        assertEquals(SaveResult.Cancelled, save().getCompleted())
    }

    class AttachingActivity : ComponentActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            exporter.attach(this)
        }

        companion object {
            lateinit var exporter: AndroidFileExporter
        }
    }

    /** Stands in for the app that owns the picked place, with [file] as its only document. */
    class OneDocument : ContentProvider() {
        lateinit var file: File
        var deletes = 0
            private set

        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))

        override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
            assertEquals("android:deleteDocument", method)
            deletes++
            return Bundle()
        }

        override fun onCreate() = true

        override fun getType(uri: Uri): String? = null

        override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?): Int = 0

        override fun delete(uri: Uri, s: String?, a: Array<String>?): Int = 0
    }

    private companion object {
        const val AUTHORITY = "one.document"
    }
}
