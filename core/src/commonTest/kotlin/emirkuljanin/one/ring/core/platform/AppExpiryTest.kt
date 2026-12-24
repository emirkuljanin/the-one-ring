package emirkuljanin.one.ring.core.platform

import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
class AppExpiryTest {
    /** A made-up profile: the readable part sits between the bytes of the signature. */
    private fun expiry(plist: String): Instant? {
        val path = Path(SystemTemporaryDirectory, "profile-${Random.nextLong()}.mobileprovision")
        val signature = byteArrayOf(0x30, 0x82.toByte(), 0xFF.toByte(), 0x00, 0xC3.toByte())
        SystemFileSystem.sink(path).buffered().use {
            it.write(signature)
            it.write(plist.encodeToByteArray())
            it.write(signature)
        }
        return try {
            profileExpiresAt(path.toString())
        } finally {
            SystemFileSystem.delete(path)
        }
    }

    @Test
    fun readsTheDateAmongTheOthers() {
        val plist = """
            <key>CreationDate</key>
            <date>2026-12-10T13:05:09Z</date>
            <key>ExpirationDate</key>
            <date>2026-12-17T13:05:09Z</date>
            <key>Name</key>
            <string>synthetic</string>
        """.trimIndent()

        assertEquals(Instant.parse("2026-12-17T13:05:09Z"), expiry(plist))
    }

    @Test
    fun anythingElseHasNoDate() {
        assertNull(expiry("<key>CreationDate</key><date>2026-12-10T13:05:09Z</date>"))
        assertNull(expiry("<key>ExpirationDate</key><date>soon</date>"))
        assertNull(expiry(""))
        assertNull(profileExpiresAt(Path(SystemTemporaryDirectory, "no-such-profile").toString()))
    }
}
