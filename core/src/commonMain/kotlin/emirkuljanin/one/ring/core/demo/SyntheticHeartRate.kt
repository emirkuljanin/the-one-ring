package emirkuljanin.one.ring.core.demo

import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.random.Random

/**
 * Deterministic, **synthetic** `hourly_hr_json` in upstream's shape (docs/data-model.md): today from midnight
 * up to [json]'s `now`, low at night and higher by day, with one hour missing.
 */
object SyntheticHeartRate {
    private const val MISSING_HOUR = 11
    private val night = 0..6
    private val workout = 17..18

    fun json(now: LocalDateTime, seed: Int = 1): String {
        val random = Random(seed)
        return buildJsonObject {
            putJsonArray("hours") {
                for (hour in 0..now.hour) {
                    val base = when (hour) {
                        in night -> 50
                        in workout -> 98
                        else -> 66
                    }
                    val median = base + random.nextInt(0, 8)
                    val low = median - 3 - random.nextInt(0, 5)
                    val high = median + 5 + random.nextInt(0, if (hour in night) 8 else 25)
                    if (hour == MISSING_HOUR) continue
                    addJsonObject {
                        put("ymd", now.date.toString())
                        put("hour", hour)
                        put("low", low.toDouble())
                        put("high", high.toDouble())
                        put("median", median.toDouble())
                    }
                }
            }
        }.toString()
    }
}
