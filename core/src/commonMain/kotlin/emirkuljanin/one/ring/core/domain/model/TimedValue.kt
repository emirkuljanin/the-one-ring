package emirkuljanin.one.ring.core.domain.model

/** One measurement of a curve over time. */
data class TimedValue(
    val unixS: Long,
    val value: Double,
)

/** Overnight, two samples further apart than this have a gap between them (docs/data-model.md → `series_t`). */
private const val MAX_GAP_S = 600L

/** The stretches without a gap longer than [maxGapS]. The samples must be in time order. */
fun List<TimedValue>.stretches(maxGapS: Long = MAX_GAP_S): List<List<TimedValue>> {
    val stretches = mutableListOf<MutableList<TimedValue>>()
    forEach { sample ->
        val last = stretches.lastOrNull()
        if (last != null &&
            sample.unixS - last.last().unixS <= maxGapS
        ) {
            last += sample
        } else {
            stretches += mutableListOf(sample)
        }
    }
    return stretches
}
