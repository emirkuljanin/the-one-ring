package emirkuljanin.one.ring.core.settings

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assume.assumeFalse
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.test.assertNull

/**
 * A corrupt settings file is replaced with empty settings instead of failing every read.
 * JVM-only, and skipped on a Windows host: DataStore replaces the file by renaming a temp file
 * over it, and Windows refuses to rename over an existing file. That's Windows file semantics,
 * not a different code path: Android and iOS (and Linux CI, which runs this test) allow it.
 */
class CorruptSettingsTest {
    @Test
    fun aCorruptFileReadsAsEmpty() = runTest {
        assumeFalse(System.getProperty("os.name").orEmpty().startsWith("Windows"))
        val dir = Files.createTempDirectory("settings-corrupt").toFile()
        File(dir, "paired_ring.preferences_pb").writeBytes(byteArrayOf(0x7f, 0x01, 0x02, 0x03, 0x04))
        File(dir, "sync_status.preferences_pb").writeBytes(byteArrayOf(0x0a, 0x7f))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val stores = SettingsStores(dir.path, scope)

            assertNull(stores.pairedRing.read().ring)
            assertNull(stores.syncStatus.last.first())
        } finally {
            scope.cancel()
            dir.deleteRecursively()
        }
    }
}
