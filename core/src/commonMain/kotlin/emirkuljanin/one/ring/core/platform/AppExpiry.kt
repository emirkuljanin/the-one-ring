package emirkuljanin.one.ring.core.platform

import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readByteArray
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * When this install of the app stops opening, or null if it doesn't or the app can't tell. Only a sideloaded
 * iPhone app has such a date: 7 days with a free Apple ID (docs/ios.md).
 */
@OptIn(ExperimentalTime::class)
expect fun appExpiresAt(): Instant?

/**
 * Reads the date from an iPhone app's provisioning profile: a signed file with a readable property list inside.
 * The file also names the Apple ID's team and the phone, so nothing else is taken from it, and it's never logged.
 */
@OptIn(ExperimentalTime::class)
internal fun profileExpiresAt(path: String): Instant? {
    val profile = try {
        SystemFileSystem.source(Path(path)).buffered().use { it.readByteArray() }
    } catch (_: IOException) {
        return null
    }
    return EXPIRATION_DATE.find(profile.decodeToString())?.let { Instant.parseOrNull(it.groupValues[1]) }
}

private val EXPIRATION_DATE = Regex("""<key>ExpirationDate</key>\s*<date>([^<]+)</date>""")
