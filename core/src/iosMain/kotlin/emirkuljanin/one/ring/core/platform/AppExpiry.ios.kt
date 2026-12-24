package emirkuljanin.one.ring.core.platform

import platform.Foundation.NSBundle
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** From the profile that signing puts into the app. The simulator's build has none. */
@OptIn(ExperimentalTime::class)
actual fun appExpiresAt(): Instant? =
    NSBundle.mainBundle.pathForResource("embedded", ofType = "mobileprovision")?.let(::profileExpiresAt)
