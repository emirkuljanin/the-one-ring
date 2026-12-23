package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.platform.AppPaths
import emirkuljanin.one.ring.core.platform.SaveResult
import emirkuljanin.one.ring.core.platform.fileExists
import emirkuljanin.one.ring.core.testing.FIXTURE_TODAY
import emirkuljanin.one.ring.core.testing.FakeFileExporter
import emirkuljanin.one.ring.core.testing.FakeRingCore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.writeString
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DataExporterTest {
    private val root = Path(SystemTemporaryDirectory, "data-exporter-${Random.nextLong()}")
    private val copy = Path(root, "export", "one-ring-$FIXTURE_TODAY.db").toString()
    private val core = FakeRingCore().apply {
        onBackup = { dest ->
            write(dest)
            2_340_000
        }
    }
    private val files = FakeFileExporter()
    private val exporter = DefaultDataExporter(
        core,
        files,
        AppPaths(dbPath = Path(root, "ring.db").toString(), settingsDir = "unused", cacheDir = root.toString()),
        today = { FIXTURE_TODAY },
    )

    private fun write(path: String) = SystemFileSystem.sink(Path(path)).buffered().use { it.writeString("synthetic") }

    @BeforeTest
    fun setUp() = SystemFileSystem.createDirectories(root)

    @AfterTest
    fun tearDown() {
        listOf(Path(copy), Path(root, "export"), Path(root, "ring.db"), root)
            .forEach { SystemFileSystem.delete(it, mustExist = false) }
    }

    @Test
    fun savesADatedCopyAndDeletesItAfterwards() = runTest {
        files.onSave = { if (fileExists(it)) SaveResult.Saved else SaveResult.NotWritten }

        assertEquals(ExportOutcome.Saved(2_340_000), exporter.export())
        assertEquals(listOf(Path(root, "ring.db").toString() to copy), core.backupCalls)
        assertEquals(listOf(copy), files.paths)
        assertFalse(fileExists(copy))
    }

    @Test
    fun cancelledAndFailedExportsLeaveNoCopyEither() = runTest {
        files.onSave = { SaveResult.Cancelled }
        assertEquals(ExportOutcome.Cancelled, exporter.export())
        assertFalse(fileExists(copy))

        files.onSave = { SaveResult.NotWritten }
        assertEquals(ExportOutcome.Failed(ExportOutcome.Failed.Reason.NotWritten), exporter.export())
        assertFalse(fileExists(copy))

        files.onSave = { SaveResult.NoPicker }
        assertEquals(ExportOutcome.Failed(ExportOutcome.Failed.Reason.NoPicker), exporter.export())
        assertFalse(fileExists(copy))
    }

    @Test
    fun aFailedBackupNeverAsksForAPlace() = runTest {
        core.onBackup = { dest ->
            write(dest) // a part of it, before the disk was full
            throw RingError.Failed("writing the backup: disk full")
        }

        assertEquals(
            ExportOutcome.Failed(ExportOutcome.Failed.Reason.NoCopy, "writing the backup: disk full"),
            exporter.export(),
        )
        assertEquals(emptyList(), files.paths)
        assertFalse(fileExists(copy))
    }

    @Test
    fun aCancelledCoroutineStillCleansUp() = runTest {
        val asking = CompletableDeferred<Unit>()
        files.onSave = {
            asking.complete(Unit)
            awaitCancellation()
        }
        val export = launch { exporter.export() }
        asking.await()
        assertTrue(fileExists(copy))

        export.cancelAndJoin()
        assertFalse(fileExists(copy))
    }

    @Test
    fun aCopyLeftByAKilledAppIsDeletedAtTheNextStart() = runTest {
        exporter.deleteLeftovers() // nothing there yet

        SystemFileSystem.createDirectories(Path(root, "export"))
        write(copy)
        exporter.deleteLeftovers()
        assertFalse(fileExists(copy))
    }

    @Test
    fun thereIsDataOnceTheDatabaseExists() {
        assertFalse(exporter.hasData())
        write(Path(root, "ring.db").toString())
        assertTrue(exporter.hasData())
    }
}
