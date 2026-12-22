package emirkuljanin.one.ring.core.demo

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.time.ExperimentalTime

/**
 * Deterministic, **synthetic** `summary_json` in upstream's shape (docs/data-model.md), for
 * demo mode, previews, screenshots and test fixtures. It's the canonical generator;
 * `:core-testing` re-exports it.
 *
 * It covers [nights] wake dates ending at [today]: one main sleep per night, a nap every 9th
 * day, two missing nights, and a 5-night stretch with SpO2 measurement off. The same
 * [seed] and [today] always give the same JSON. No real person's data is involved.
 *
 * Extend it whenever a feature needs a field that isn't generated yet.
 */
@OptIn(ExperimentalTime::class)
object SyntheticSummary {
    private const val EPOCH_S = 30
    private const val SPO2_POINTS = 240

    fun json(today: LocalDate, timeZone: TimeZone, nights: Int = 60, seed: Int = 1): String =
        build(today, timeZone, nights, seed).toString()

    fun build(today: LocalDate, timeZone: TimeZone, nights: Int = 60, seed: Int = 1): JsonObject {
        val random = Random(seed)
        val missing = setOf(17, 38)
        val spo2Off = 8..12
        val nightsJson = buildJsonArray {
            for (daysAgo in nights - 1 downTo 0) {
                if (daysAgo in missing) continue
                val wakeDate = today.minus(DatePeriod(days = daysAgo))
                add(mainSleep(wakeDate, timeZone, random, spo2Measured = daysAgo !in spo2Off))
                if (daysAgo % 9 == 4) add(nap(wakeDate, timeZone, random))
            }
        }
        val generatedAt = LocalDateTime(today, LocalTime(8, 30)).toInstant(timeZone).epochSeconds.toDouble()
        return buildJsonObject {
            put("generated_at", generatedAt)
            put("nights", nightsJson)
            putJsonObject("sleep_debt") { put("need_h", 7.9) }
            putJsonObject("device") {
                put("battery_pct", 63)
                put("battery_fresh_hours", 2.4)
                putJsonArray("measuring") {
                    add(feature("SpO2", "spo2", on = true))
                    add(feature("Daytime HR", "daytime_hr", on = true))
                }
            }
        }
    }

    private fun mainSleep(wakeDate: LocalDate, tz: TimeZone, random: Random, spo2Measured: Boolean): JsonObject {
        val inBedMin = 390 + random.nextInt(0, 110) // 6.5–8.3 h
        val wake = LocalDateTime(
            wakeDate,
            LocalTime(6 + random.nextInt(0, 2), random.nextInt(0, 60)),
        ).toInstant(tz).epochSeconds
        val start = wake - inBedMin * 60L
        val stages = stages(inBedMin * 60 / EPOCH_S, random)
        val counts = (1..4).associateWith { code -> stages.count { it == code } }
        val asleepEpochs = counts.getValue(1) + counts.getValue(2) + counts.getValue(3)
        fun pct(code: Int) = (counts.getValue(code) * 1000.0 / stages.size).roundToInt() / 10.0
        val rhr = 50.0 + random.nextInt(0, 9)
        val hrv = 38.0 + random.nextInt(0, 26)
        val spo2 = if (spo2Measured) spo2(95 + random.nextInt(0, 4), start, wake, wakeDate) else emptyList()
        return buildJsonObject {
            put("wake_ymd", wakeDate.toString())
            put("start_unix", start)
            put("end_unix", wake)
            put("in_bed_h", (inBedMin / 6.0).roundToInt() / 10.0)
            put("rhr", rhr)
            put("hrv_ms", hrv)
            put("spo2_mean", if (spo2.isEmpty()) null else spo2.map { it.second }.average().roundToInt().toDouble())
            putJsonObject("series_t") {
                putJsonArray("spo2") {
                    spo2.forEach { (at, percent) ->
                        addJsonArray {
                            add(at)
                            add(percent)
                        }
                    }
                }
            }
            put("skin_temp", (335 + random.nextInt(0, 12)) / 10.0)
            put("breath_rate", (138 + random.nextInt(0, 20)) / 10.0)
            put("efficiency", (asleepEpochs * 1000.0 / stages.size).roundToInt() / 10.0)
            put("deep_pct", pct(1))
            put("light_pct", pct(2))
            put("rem_pct", pct(3))
            put("wake_pct", pct(4))
            put("staging_source", "ring")
            put("stages_t0_unix", start)
            put("stages_full", JsonArray(stages.map { JsonPrimitive(it) }))
            putJsonObject("metrics") { put("asleep_min", asleepEpochs * 0.5) }
        }
    }

    /**
     * Points of (unix_s, %), at most 240 as upstream sends them: around [usual] with a few short dips, and a
     * stretch without samples in every third night. It has its own random numbers, so the rest stays the same.
     */
    private fun spo2(usual: Int, start: Long, wake: Long, wakeDate: LocalDate): List<Pair<Long, Int>> {
        val random = Random(wakeDate.toEpochDays())
        val step = (wake - start) / SPO2_POINTS
        val gap = if (wakeDate.day % 3 == 0) 100..115 else IntRange.EMPTY
        return (0 until SPO2_POINTS).filter { it !in gap }.map { i ->
            val dip = if (random.nextInt(25) == 0) random.nextInt(2, 5) else 0
            start + i * step to (usual + random.nextInt(-1, 2) - dip).coerceIn(85, 100)
        }
    }

    private fun nap(wakeDate: LocalDate, tz: TimeZone, random: Random): JsonObject {
        val inBedMin = 25 + random.nextInt(0, 30)
        val wake = LocalDateTime(wakeDate, LocalTime(15, random.nextInt(0, 60))).toInstant(tz).epochSeconds
        return buildJsonObject {
            put("wake_ymd", wakeDate.toString())
            put("start_unix", wake - inBedMin * 60L)
            put("end_unix", wake)
            put("in_bed_h", (inBedMin / 6.0).roundToInt() / 10.0)
            put("rhr", 58.0)
            putJsonObject("metrics") { put("asleep_min", inBedMin * 0.8) }
        }
    }

    /**
     * A plausible hypnogram: ~90-min cycles, deep early, REM later, brief awakenings.
     * Codes: 1 deep, 2 light, 3 REM, 4 awake.
     */
    private fun stages(epochs: Int, random: Random): List<Int> = List(epochs) { i ->
        val minute = i * EPOCH_S / 60
        val progress = i.toDouble() / epochs
        val inCycle = minute % 90
        when {
            minute < 12 -> if (random.nextInt(4) == 0) 4 else 2

            // brief awakenings: about 90 % efficiency
            random.nextInt(30) == 0 -> 4

            inCycle < 20 && progress < 0.55 -> 1

            inCycle in 62..89 && progress > 0.25 -> 3

            else -> 2
        }
    }

    private fun feature(name: String, id: String, on: Boolean) = buildJsonObject {
        put("name", name)
        put("on", on)
        put("feature", id)
    }
}
