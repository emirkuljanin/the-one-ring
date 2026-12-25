package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.data.dto.NightDto
import emirkuljanin.one.ring.core.data.dto.ProfileDto
import emirkuljanin.one.ring.core.data.dto.SummaryDto
import emirkuljanin.one.ring.core.domain.model.ActivityDay
import emirkuljanin.one.ring.core.domain.model.AsleepSignal
import emirkuljanin.one.ring.core.domain.model.CaloriesFor
import emirkuljanin.one.ring.core.domain.model.Hypnogram
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.Person
import emirkuljanin.one.ring.core.domain.model.Sex
import emirkuljanin.one.ring.core.domain.model.SleepStage
import emirkuljanin.one.ring.core.domain.model.StageMinutes
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.model.TimedValue
import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * DTO to domain. Nights without a parseable wake date are dropped, because they can't be placed on a day.
 *
 * @param person who the calories were asked for. They only count as theirs when upstream says it used them.
 */
@OptIn(ExperimentalTime::class)
internal fun SummaryDto.toDomain(person: Person? = null): Summary = Summary(
    nights = nights.orEmpty().mapNotNull { it.toDomain() }.sortedBy { it.startUnixS ?: 0 },
    generatedAt = generatedAt?.let { Instant.fromEpochMilliseconds((it * MILLIS_PER_SECOND).toLong()) },
    spo2MeasurementOn = device?.measuring?.firstOrNull { it.feature == SPO2_FEATURE }?.on,
    activityDays = activityDays(),
    caloriesFor = caloriesFor(person),
    sleepNeedHours = sleepDebt?.needH?.takeIf { it > 0 },
    ring = device?.ringInfo(),
    battery = device?.battery(generatedAt),
    asleepSignal = asleepSignal.orEmpty().mapNotNull {
        AsleepSignal(it.value ?: return@mapNotNull null, it.count ?: 0, it.hrBpm, it.motionCount)
    },
)

private val upstreamDefault = Person(Sex.Male, ageYears = 30, weightKg = 75.0)

private fun SummaryDto.caloriesFor(person: Person?): CaloriesFor = when {
    person != null && profile?.isFor(person) == true -> CaloriesFor.User
    profile?.isFor(upstreamDefault) == true -> CaloriesFor.DefaultPerson
    else -> CaloriesFor.Unknown
}

private fun ProfileDto.isFor(person: Person): Boolean =
    sex == person.sex.code && age == person.ageYears.toDouble() && weightKg == person.weightKg

/** Upstream's code. */
private val Sex.code: String
    get() = when (this) {
        Sex.Female -> "F"
        Sex.Male -> "M"
        Sex.Unspecified -> "O"
    }

/** Days without a parseable date are dropped. */
private fun SummaryDto.activityDays(): List<ActivityDay> = activityDaily.orEmpty().mapNotNull { (key, day) ->
    val date = runCatching { LocalDate.parse(key) }.getOrNull() ?: return@mapNotNull null
    ActivityDay(
        date = date,
        steps = day.steps?.roundToInt(),
        activeKcal = day.activeKcal?.roundToInt(),
        totalKcal = day.totalKcal?.roundToInt(),
        distanceM = day.distanceM,
        intensityByHour = byHour(activityProfile?.get(key).orEmpty()),
    )
}.sortedBy { it.date }

private fun byHour(quarterHours: List<Double?>): List<Double> = if (quarterHours.size != QUARTERS_PER_DAY) {
    emptyList()
} else {
    quarterHours.chunked(QUARTERS_PER_HOUR) { hour -> hour.sumOf { it ?: 0.0 } / QUARTERS_PER_HOUR }
}

private fun NightDto.toDomain(): Night? {
    val date = wakeYmd?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
    val epochs = stagesFull.orEmpty().map(SleepStage::fromCode)
    val night = Night(
        wakeDate = date,
        startUnixS = startUnix,
        endUnixS = endUnix,
        inBedHours = inBedH,
        asleepMin = metrics?.asleepMin,
        efficiencyPct = efficiency,
        restingHrBpm = rhr,
        hrvRmssdMs = hrvMs,
        spo2Percent = spo2Mean,
        spo2Curve = seriesT?.spo2.orEmpty().mapNotNull(::timedValue).sortedBy { it.unixS },
        hypnogram = hypnogram(epochs),
        skinTemperatureC = skinTemp,
        breathsPerMin = breathRate,
        stagesEstimated = stagingSource == ESTIMATED_STAGES,
    )
    return night.copy(
        stageMinutes = StageMinutes.fromEpochs(epochs) ?: StageMinutes.fromShares(stageShares(), night.inBedMin),
    )
}

internal fun timedValue(point: List<Double?>): TimedValue? {
    val unixS = point.getOrNull(0) ?: return null
    val value = point.getOrNull(1) ?: return null
    return TimedValue(unixS.roundToLong(), value)
}

private fun NightDto.hypnogram(epochs: List<SleepStage?>): Hypnogram? {
    if (epochs.all { it == null }) return null
    val start = stagesT0Unix?.roundToLong() ?: startUnix ?: return null
    return Hypnogram(start, epochs)
}

private fun NightDto.stageShares(): Map<SleepStage, Double?> = mapOf(
    SleepStage.Deep to deepPct,
    SleepStage.Light to lightPct,
    SleepStage.Rem to remPct,
    SleepStage.Awake to wakePct,
)

private const val MILLIS_PER_SECOND = 1000.0
private const val SPO2_FEATURE = "spo2"
private const val ESTIMATED_STAGES = "signals"
private const val QUARTERS_PER_HOUR = 4
private const val QUARTERS_PER_DAY = 96
