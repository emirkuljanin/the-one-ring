package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.platform.AppPaths
import emirkuljanin.one.ring.core.platform.FileExporter
import emirkuljanin.one.ring.core.platform.fileExists
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.io.IOException
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** Device → "Data export": a copy of `ring.db` in a file the user picks. It never includes the auth key. */
interface DataExporter {
    /** Whether there is a database file. It can still be empty, after a first sync that broke off. */
    fun hasData(): Boolean

    /** Ends in an outcome, never in an exception (except cancellation). */
    suspend fun export(): ExportOutcome
}

sealed interface ExportOutcome {
    data class Saved(val bytes: Long) : ExportOutcome
    data object Cancelled : ExportOutcome

    /** [message] completes "Export failed: …". */
    data class Failed(val message: String) : ExportOutcome
}

/**
 * [DataExporter] through a temporary copy: SQLite can't write to the places a file picker offers.
 * The copy has the suggested name (iOS takes the name from the file) and is deleted afterwards.
 */
class DefaultDataExporter(
    private val ringCore: RingCore,
    private val fileExporter: FileExporter,
    private val paths: AppPaths,
    private val today: () -> LocalDate,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : DataExporter {
    private val directory = Path(paths.cacheDir, "export")
    private val oneAtATime = Mutex()

    override fun hasData(): Boolean = fileExists(paths.dbPath)

    override suspend fun export(): ExportOutcome = oneAtATime.withLock {
        val copy = Path(directory, "one-ring-${today()}.db").toString()
        try {
            withContext(dispatcher) { SystemFileSystem.createDirectories(directory) }
            val bytes = ringCore.backupDatabase(paths.dbPath, copy)
            if (fileExporter.save(copy)) ExportOutcome.Saved(bytes) else ExportOutcome.Cancelled
        } catch (e: RingError) {
            ExportOutcome.Failed(e.message.orEmpty())
        } catch (_: IOException) {
            ExportOutcome.Failed("no temporary file could be made")
        } finally {
            deleteCopies()
        }
    }

    /** Call at every start: a copy stays behind when the app is killed while the user picks a place. */
    suspend fun deleteLeftovers() = oneAtATime.withLock { deleteCopies() }

    private suspend fun deleteCopies() = withContext(NonCancellable + dispatcher) {
        try {
            if (SystemFileSystem.exists(directory)) SystemFileSystem.list(directory).forEach(SystemFileSystem::delete)
        } catch (_: IOException) {
            // Only we can read it, and the next start tries again.
        }
    }
}
