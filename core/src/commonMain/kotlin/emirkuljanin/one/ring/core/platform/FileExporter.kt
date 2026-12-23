package emirkuljanin.one.ring.core.platform

import emirkuljanin.one.ring.core.RingError

/**
 * Lets the user pick where a copy of a file goes, with the system's own file picker. It shows UI, so
 * `AndroidFileExporter` is in `:androidApp`, and `IosFileExporter` in `:composeApp`'s iosMain.
 */
interface FileExporter {
    /** Suggests the name of the file at [path] and copies it. [path] stays where it is. */
    suspend fun save(path: String): SaveResult
}

enum class SaveResult {
    Saved,

    /** By the user, or because there was no screen to ask on. */
    Cancelled,

    /** The phone has no app to pick a place with. */
    NoPicker,
    NotWritten,
}

/** The default where no platform implementation is wired, such as previews. */
class UnavailableFileExporter : FileExporter {
    override suspend fun save(path: String): SaveResult = throw RingError.NotBuiltYet("Data export")
}
