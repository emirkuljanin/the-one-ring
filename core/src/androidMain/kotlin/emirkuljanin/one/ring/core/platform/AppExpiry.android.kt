package emirkuljanin.one.ring.core.platform

import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Android apps don't expire. */
@OptIn(ExperimentalTime::class)
actual fun appExpiresAt(): Instant? = null
