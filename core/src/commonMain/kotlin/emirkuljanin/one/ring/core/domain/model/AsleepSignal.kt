package emirkuljanin.one.ring.core.domain.model

/**
 * One value of the ring's own asleep signal, over all the data so far. 0 is awake and 1 is asleep. The ring can also
 * send 2, and nobody knows what that means: the averages are there to find out (docs/data-model.md).
 */
data class AsleepSignal(
    val value: Int,
    val count: Int,
    /** `null` when the ring measured none at those moments. */
    val heartRateBpm: Double? = null,
    /** The ring's movement count per reading, 0 to 119. */
    val movement: Double? = null,
)
