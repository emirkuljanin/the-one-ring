package emirkuljanin.one.ring.core.platform

import emirkuljanin.one.ring.core.RingError

/**
 * Lets the user pick where a copy of a file goes, with the system's own file picker. It shows UI, so
 * `AndroidFileExporter` is in `:androidApp`, and `IosFileExporter` in `:composeApp`'s iosMain.
 */
interface FileExporter {
    /**
     * Suggests the name of the file at [path] and copies it. [path] stays where it is.
     *
     * @return false when the user cancelled, or there was no screen to ask on.
     * @throws RingError.Failed when the copy couldn't be written. The message completes "Export failed: …".
     */
    suspend fun save(path: String): Boolean
}

/** The default where no platform implementation is wired, such as previews. */
class UnavailableFileExporter : FileExporter {
    override suspend fun save(path: String): Boolean = throw RingError.NotBuiltYet("Data export")
}
