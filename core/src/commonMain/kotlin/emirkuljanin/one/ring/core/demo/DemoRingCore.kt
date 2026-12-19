package emirkuljanin.one.ring.core.demo

import emirkuljanin.one.ring.core.RingCore
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * Demo-mode [RingCore] (docs/product.md → Demo mode).
 * - Queries return [SyntheticSummary] data ending today, so the app looks alive on the
 *   emulator, in previews and in the iOS CI screenshot, without a ring.
 * - [coreVersion] still asks the real core, so Device → Diagnostics keeps proving the Rust
 *   bridge works.
 */
@OptIn(ExperimentalTime::class)
class DemoRingCore(
    private val real: RingCore,
    private val clock: Clock,
    private val timeZone: TimeZone,
) : RingCore {
    override suspend fun coreVersion(): String = real.coreVersion()

    override suspend fun summaryJson(dbPath: String, tzOffsetHours: Double): String =
        SyntheticSummary.json(today = clock.todayIn(timeZone), timeZone = timeZone)
}
