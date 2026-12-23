package emirkuljanin.one.ring.core.demo

import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlin.math.roundToInt

/**
 * Deterministic, **synthetic** `device.battery_history` in upstream's shape (docs/data-model.md): a reading every
 * half hour for 14 days, two charges, and six hours without readings.
 */
internal object SyntheticBattery {
    private const val DAYS = 14
    private const val STEP_S = 1_800
    private const val STEPS = DAYS * 86_400 / STEP_S
    private val missing = 300..311

    /** Points of (unix_s, %), oldest first, ending at [newestUnixS]. */
    fun history(newestUnixS: Long): List<Pair<Long, Int>> {
        var level = 94.0
        var charging = false
        return (0..STEPS).map { i ->
            if (i > 0) level = if (charging) (level + 30).coerceAtMost(100.0) else level - 0.28
            if (level < 22) charging = true
            if (level >= 100) charging = false
            newestUnixS - (STEPS - i) * STEP_S to level.roundToInt()
        }.filterIndexed { i, _ -> i !in missing }
    }
}

/** Upstream's `[[unix_s, value], …]`. */
internal fun timedPoints(values: List<Pair<Long, Int>>) = buildJsonArray {
    values.forEach { (at, value) ->
        addJsonArray {
            add(at)
            add(value)
        }
    }
}
