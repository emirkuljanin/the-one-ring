package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.data.dto.NightDto
import emirkuljanin.one.ring.core.data.dto.SummaryDto
import emirkuljanin.one.ring.core.domain.model.Hypnogram
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.SleepStage
import emirkuljanin.one.ring.core.domain.model.StageMinutes
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.model.TimedValue
import kotlinx.datetime.LocalDate
import kotlin.math.roundToLong
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** DTO to domain. Nights without a parseable wake date are dropped, because they can't be placed on a day. */
@OptIn(ExperimentalTime::class)
internal fun SummaryDto.toDomain(): Summary = Summary(
    nights = nights.orEmpty().mapNotNull { it.toDomain() }.sortedBy { it.startUnixS ?: 0 },
    generatedAt = generatedAt?.let { Instant.fromEpochMilliseconds((it * MILLIS_PER_SECOND).toLong()) },
    spo2MeasurementOn = device?.measuring?.firstOrNull { it.feature == SPO2_FEATURE }?.on,
)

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
    )
    return night.copy(
        stageMinutes = StageMinutes.fromEpochs(epochs) ?: StageMinutes.fromShares(stageShares(), night.inBedMin),
    )
}

private fun timedValue(point: List<Double?>): TimedValue? {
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
