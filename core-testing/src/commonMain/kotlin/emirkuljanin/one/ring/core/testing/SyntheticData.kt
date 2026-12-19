package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.demo.SyntheticSummary
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/** A fixed "today" for deterministic fixtures. */
val FIXTURE_TODAY: LocalDate = LocalDate(2026, 12, 18)

/**
 * Synthetic `summary_json` for tests. It wraps the canonical demo generator
 * (`core/demo/SyntheticSummary`), so fixtures and demo mode never drift apart.
 */
fun syntheticSummaryJson(
    nights: Int = 30,
    seed: Int = 1,
    today: LocalDate = FIXTURE_TODAY,
    timeZone: TimeZone = TimeZone.UTC,
): String = SyntheticSummary.json(today = today, timeZone = timeZone, nights = nights, seed = seed)
