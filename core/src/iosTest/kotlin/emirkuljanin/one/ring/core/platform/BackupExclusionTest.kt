package emirkuljanin.one.ring.core.platform

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalForeignApi::class)
class BackupExclusionTest {
    @Test
    fun theDirectoryIsMarked() {
        val directory = NSTemporaryDirectory() + NSUUID().UUIDString
        val files = NSFileManager.defaultManager
        files.createDirectoryAtPath(directory, withIntermediateDirectories = true, attributes = null, error = null)

        assertTrue(excludeFromBackup(directory))

        val values = NSURL.fileURLWithPath(directory, isDirectory = true)
            .resourceValuesForKeys(listOf(NSURLIsExcludedFromBackupKey), error = null)
        assertEquals<Any?>(true, values?.get(NSURLIsExcludedFromBackupKey))
        files.removeItemAtPath(directory, error = null)
    }

    @Test
    fun aMissingDirectoryIsReported() {
        assertEquals(false, excludeFromBackup(NSTemporaryDirectory() + NSUUID().UUIDString))
    }
}
