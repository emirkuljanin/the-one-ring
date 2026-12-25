package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingError
import kotlinx.datetime.TimeZone
import kotlinx.datetime.offsetAt
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

// What every JSON query on the ring database shares.

/** Hours from UTC, as the Rust queries want it. Fractional in some places, such as India. */
@OptIn(ExperimentalTime::class)
internal fun TimeZone.offsetHoursAt(instant: Instant): Double = offsetAt(instant).totalSeconds / SECONDS_PER_HOUR

/** Errors from upstream and SQLite can include the DB path, so keep only the first clause. */
internal fun String.toQueryError(): RingError.Query =
    RingError.Query(substringBefore(" in /").substringBefore(": /").substringBefore(" — ").take(MAX_DETAIL_CHARS))

private const val SECONDS_PER_HOUR = 3600.0
private const val MAX_DETAIL_CHARS = 160
