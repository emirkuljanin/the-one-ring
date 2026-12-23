package emirkuljanin.one.ring.core.domain.model

import kotlinx.datetime.LocalDate
import kotlin.math.round

/**
 * One calendar day of movement. Upstream estimates all of it from movement intensity: the steps aren't counted, and
 * the calories assume a standard person (docs/data-model.md → `activity_daily`).
 */
data class ActivityDay(
    val date: LocalDate,
    val steps: Int?,
    val activeKcal: Int?,
    /** Active calories plus those of a whole day at rest, also while the day isn't over. */
    val totalKcal: Int?,
    val distanceM: Double?,
    /**
     * Average intensity above rest for each of the 24 hours, in MET. Empty when unknown. 0 can also mean that the
     * ring wasn't worn: upstream doesn't tell these apart.
     */
    val intensityByHour: List<Double> = emptyList(),
) {
    /** Hours with about 15 minutes of walking, or as much of something else. `null` when unknown. */
    val activeHours: Int?
        get() = intensityByHour.takeIf { it.isNotEmpty() }?.count { rounded(it) >= ACTIVE_HOUR_MET }

    /** An average of exactly 0.5 is often a hair less in floating point. */
    private fun rounded(met: Double) = round(met * ROUNDING) / ROUNDING

    private companion object {
        const val ROUNDING = 1_000
    }
}

/** Walking is about 2 MET above rest, so a quarter of an hour of it averages this over the hour. */
const val ACTIVE_HOUR_MET: Double = 0.5
