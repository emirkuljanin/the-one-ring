package emirkuljanin.one.ring.core.demo

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** Made-up `asleep_signal_json`. The value 2 is missing, as on a ring that never sent it. */
internal object SyntheticAsleepSignal {
    fun json(): String = buildJsonObject {
        putJsonArray("values") {
            add(readings(value = 0, count = 5_200, hr = 63.4, motion = 6.8))
            add(readings(value = 1, count = 42_600, hr = 52.1, motion = 0.6))
        }
    }.toString()

    private fun readings(value: Int, count: Int, hr: Double, motion: Double): JsonObject = buildJsonObject {
        put("value", value)
        put("count", count)
        put("hr_bpm", hr)
        put("motion_count", motion)
    }
}
