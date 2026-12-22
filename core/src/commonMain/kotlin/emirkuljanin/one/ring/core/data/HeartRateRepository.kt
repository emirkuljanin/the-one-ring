package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.dto.HourDto
import emirkuljanin.one.ring.core.data.dto.HourlyHrDto
import emirkuljanin.one.ring.core.domain.model.HourHeartRate
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** Heart rate by the hour. Only the Heart screen needs it, so it isn't part of the shared summary. */
interface HeartRateRepository {
    /**
     * The hours of [date] with a measurement, in order. Call it only once a summary is loaded: then there is
     * a database to read.
     */
    suspend fun hours(date: LocalDate): Result<List<HourHeartRate>>
}

/** [HeartRateRepository] over [RingCore.hourlyHrJson]. */
@OptIn(ExperimentalTime::class)
class DefaultHeartRateRepository(
    private val ringCore: RingCore,
    private val dbPath: String,
    private val clock: Clock,
    private val timeZone: TimeZone,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : HeartRateRepository {
    override suspend fun hours(date: LocalDate): Result<List<HourHeartRate>> {
        val json = try {
            ringCore.hourlyHrJson(dbPath, timeZone.offsetHoursAt(clock.now()), DAYS)
        } catch (e: RingError) {
            return Result.failure(e)
        }
        return withContext(dispatcher) { decode(json, date) }
    }

    private fun decode(json: String, date: LocalDate): Result<List<HourHeartRate>> {
        val dto = try {
            JsonFormat.decodeFromString<HourlyHrDto>(json)
        } catch (_: IllegalArgumentException) {
            // A fixed message: kotlinx messages quote the JSON input, which is health data.
            return Result.failure(RingError.Query("couldn't decode the heart rate"))
        }
        dto.error?.let { return Result.failure(it.toQueryError()) }
        val hours = dto.hours.orEmpty().filter { it.ymd == date.toString() }.mapNotNull { it.toDomain() }
        return Result.success(hours.sortedBy { it.hour })
    }

    private fun HourDto.toDomain(): HourHeartRate? =
        HourHeartRate(hour ?: return null, low ?: return null, high ?: return null, median ?: return null)

    private companion object {
        /** Counted back from the newest reading, not from midnight: 2 always covers a whole day. */
        const val DAYS = 2
    }
}
