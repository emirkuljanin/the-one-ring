package emirkuljanin.one.ring.core.domain.model

/** One measurement of an overnight curve. */
data class TimedValue(
    val unixS: Long,
    val value: Double,
)

/** Two samples further apart than this have a gap between them (docs/data-model.md → `series_t`). */
private const val MAX_GAP_S = 600L

/** The stretches without a gap. The samples must be in time order. */
fun List<TimedValue>.stretches(): List<List<TimedValue>> {
    val stretches = mutableListOf<MutableList<TimedValue>>()
    forEach { sample ->
        val last = stretches.lastOrNull()
        if (last != null &&
            sample.unixS - last.last().unixS <= MAX_GAP_S
        ) {
            last += sample
        } else {
            stretches += mutableListOf(sample)
        }
    }
    return stretches
}
