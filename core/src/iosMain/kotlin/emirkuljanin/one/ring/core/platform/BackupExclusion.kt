package emirkuljanin.one.ring.core.platform

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey

/**
 * Keeps an existing directory, with everything in it now and later, out of iCloud and computer backups: Android's
 * `allowBackup="false"`, for iOS. On the directory, because a rewritten file would lose its own mark.
 *
 * @return whether iOS accepted it.
 */
@OptIn(ExperimentalForeignApi::class)
fun excludeFromBackup(directory: String): Boolean = NSURL.fileURLWithPath(directory, isDirectory = true)
    .setResourceValue(true, forKey = NSURLIsExcludedFromBackupKey, error = null)
