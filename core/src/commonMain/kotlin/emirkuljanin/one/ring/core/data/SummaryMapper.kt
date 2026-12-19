package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.data.dto.NightDto
import emirkuljanin.one.ring.core.data.dto.SummaryDto
import emirkuljanin.one.ring.core.domain.model.Night
import emirkuljanin.one.ring.core.domain.model.Summary
import kotlinx.datetime.LocalDate
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** DTO to domain. Nights without a parseable wake date are dropped, because they can't be placed on a day. */
@OptIn(ExperimentalTime::class)
internal fun SummaryDto.toDomain(): Summary = Summary(
    nights = nights.orEmpty().mapNotNull { it.toDomain() }.sortedBy { it.startUnixS ?: 0 },
    generatedAt = generatedAt?.let { Instant.fromEpochMilliseconds((it * MILLIS_PER_SECOND).toLong()) },
)

private fun NightDto.toDomain(): Night? {
    val date = wakeYmd?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
    return Night(
        wakeDate = date,
        startUnixS = startUnix,
        endUnixS = endUnix,
        inBedHours = inBedH,
        asleepMin = metrics?.asleepMin,
        efficiencyPct = efficiency,
        restingHrBpm = rhr,
        hrvRmssdMs = hrvMs,
        spo2Percent = spo2Mean,
    )
}

private const val MILLIS_PER_SECOND = 1000.0
