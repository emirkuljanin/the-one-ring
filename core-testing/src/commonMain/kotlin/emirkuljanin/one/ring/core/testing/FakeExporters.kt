package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.data.DataExporter
import emirkuljanin.one.ring.core.data.ExportOutcome
import emirkuljanin.one.ring.core.platform.FileExporter
import emirkuljanin.one.ring.core.platform.SaveResult
import kotlinx.coroutines.CompletableDeferred

/** [FileExporter] that answers with [onSave]. */
class FakeFileExporter(var onSave: suspend (String) -> SaveResult = { SaveResult.Saved }) : FileExporter {
    val paths = mutableListOf<String>()

    override suspend fun save(path: String): SaveResult {
        paths += path
        return onSave(path)
    }
}

/** [DataExporter] with a fixed [outcome]. When [gate] is set, [export] waits for it. */
class FakeDataExporter(
    var hasData: Boolean = true,
    var outcome: ExportOutcome = ExportOutcome.Saved(bytes = 2_340_000),
) : DataExporter {
    var gate: CompletableDeferred<Unit>? = null
    var exports = 0
        private set

    override fun hasData(): Boolean = hasData

    override suspend fun export(): ExportOutcome {
        exports++
        gate?.await()
        return outcome
    }
}
