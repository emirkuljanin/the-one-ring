package emirkuljanin.one.ring.core.demo

import emirkuljanin.one.ring.core.domain.model.Person
import emirkuljanin.one.ring.core.domain.model.Sex
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toInstant
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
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
 * It covers [nights] wake dates ending today: one main sleep per night, a nap every 9th
 * day, two missing nights, and a 5-night stretch without SpO2 values. Each day but the missing two
 * has activity. The same [seed] and day always give the same JSON. No real person's data is involved.
 *
 * Extend it whenever a feature needs a field that isn't generated yet.
 */
@OptIn(ExperimentalTime::class)
object SyntheticSummary {
    private const val EPOCH_S = 30
    private const val SPO2_POINTS = 240
    private const val QUARTERS_PER_DAY = 96
    private const val QUARTER_S = 900

    /** The newest battery reading is from just before the demo's last sync, three hours ago. */
    private const val BATTERY_AGE_S = 11_520
    private const val DEMO_RESTING_KCAL_PER_KG = 23.3

    /** Upstream's default. */
    private val defaultPerson = Person(Sex.Male, ageYears = 30, weightKg = 75.0)

    fun json(now: LocalDateTime, timeZone: TimeZone, nights: Int = 60, seed: Int = 1, person: Person? = null): String =
        build(now, timeZone, nights, seed, person ?: defaultPerson).toString()

    private fun build(now: LocalDateTime, timeZone: TimeZone, nights: Int, seed: Int, person: Person): JsonObject {
        val today = now.date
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
        val generatedAt = now.toInstant(timeZone).epochSeconds
        val battery = SyntheticBattery.history(newestUnixS = generatedAt - BATTERY_AGE_S)
        return buildJsonObject {
            put("generated_at", generatedAt.toDouble())
            put("nights", nightsJson)
            val days = (nights - 1 downTo 0).filter { it !in missing }.map { today.minus(DatePeriod(days = it)) }
            putActivity(days, now, person.weightKg)
            putJsonObject("profile") {
                put("sex", upstreamCodes.getValue(person.sex))
                put("age", person.ageYears.toDouble())
                put("weight_kg", person.weightKg)
            }
            putJsonObject("sleep_debt") { put("need_h", 7.9) }
            put("asleep_signal", SyntheticAsleepSignal.json())
            putJsonObject("device") {
                put("serial", DemoRingCore.DEMO_SERIAL)
                put("firmware", DemoRingCore.DEMO_FIRMWARE)
                put("total_events", DemoRingCore.DEMO_STORED_EVENTS)
                put("battery_pct", battery.last().second)
                put("battery_fresh_hours", BATTERY_AGE_S / 3600.0)
                put("battery_history", timedPoints(battery))
                putJsonArray("measuring") {
                    add(feature("SpO2", "spo2", on = true))
                    add(feature("Daytime HR", "daytime_hr", on = true))
                }
            }
        }
    }

    /** Written out here on purpose: with the mapper's own codes, a wrong one would go unnoticed in demo mode. */
    private val upstreamCodes = mapOf(Sex.Female to "F", Sex.Male to "M", Sex.Unspecified to "O")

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
                put("spo2", timedPoints(spo2))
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

    /** Upstream's `activity_daily` and `activity_profile`. Today ends [now]. */
    private fun JsonObjectBuilder.putActivity(days: List<LocalDate>, now: LocalDateTime, weightKg: Double) {
        val intensity = days.associateWith { day ->
            val passed = if (day == now.date) now.time.toSecondOfDay() / QUARTER_S else QUARTERS_PER_DAY
            intensity(day).mapIndexed { i, met -> if (i < passed) met else 0.0 }
        }
        putJsonObject("activity_daily") {
            intensity.forEach { (day, quarters) ->
                val steps = quarters.sumOf { stepsPerMinute(it) * 15 } / 100 * 100
                val activeKcal = (quarters.sum() * weightKg / 4).roundToInt()
                putJsonObject(day.toString()) {
                    put("steps", steps)
                    put("active_kcal", activeKcal)
                    put("total_kcal", (DEMO_RESTING_KCAL_PER_KG * weightKg).roundToInt() + activeKcal)
                    put("distance_m", steps * 0.762)
                }
            }
        }
        putJsonObject("activity_profile") {
            intensity.forEach { (day, quarters) -> put(day.toString(), JsonArray(quarters.map { JsonPrimitive(it) })) }
        }
    }

    /** MET above rest per quarter-hour: some walks every day, a run every third. It has its own random numbers. */
    private fun intensity(day: LocalDate): List<Double> {
        val random = Random(day.toEpochDays() + 1)
        val walks = List(3 + random.nextInt(5)) { random.nextInt(30, 88) }
        val run = if (day.day % 3 == 1) 72..73 else IntRange.EMPTY
        return List(QUARTERS_PER_DAY) { i ->
            when {
                i in run -> 6.5
                i in walks -> random.nextInt(160, 300) / 100.0
                i in 28..91 -> random.nextInt(10, 50) / 100.0
                else -> 0.0
            }
        }
    }

    /** Upstream's own rule: 150 a minute from 7 MET, 105 from 2.5 MET. */
    private fun stepsPerMinute(aboveRest: Double): Int = when {
        aboveRest >= 6.0 -> 150
        aboveRest >= 1.5 -> 105
        else -> 0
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
