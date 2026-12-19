package emirkuljanin.one.ring.core.platform

import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem

/** Whether a file exists, from common code (kotlinx-io, so there's no java.io in commonMain). */
fun fileExists(path: String): Boolean = SystemFileSystem.exists(Path(path))
