package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.dto.AsleepSignalDto
import emirkuljanin.one.ring.core.data.dto.AsleepSignalValueDto
import emirkuljanin.one.ring.core.domain.model.AsleepSignal

/** The counts of the ring's asleep signal. Only Diagnostics needs them, so they aren't part of the shared summary. */
interface AsleepSignalRepository {
    /**
     * In order of value. A value the ring never sent is missing. Call it only once a summary is loaded: then there is
     * a database to read.
     */
    suspend fun counts(): Result<List<AsleepSignal>>
}

/** [AsleepSignalRepository] over [RingCore.asleepSignalJson]. */
class DefaultAsleepSignalRepository(
    private val ringCore: RingCore,
    private val dbPath: String,
) : AsleepSignalRepository {
    override suspend fun counts(): Result<List<AsleepSignal>> = try {
        decode(ringCore.asleepSignalJson(dbPath))
    } catch (e: RingError) {
        Result.failure(e)
    }

    private fun decode(json: String): Result<List<AsleepSignal>> {
        val dto = try {
            JsonFormat.decodeFromString<AsleepSignalDto>(json)
        } catch (_: IllegalArgumentException) {
            // A fixed message: kotlinx messages quote the JSON input, which is health data.
            return Result.failure(RingError.Query("couldn't decode the asleep signal"))
        }
        dto.error?.let { return Result.failure(it.toQueryError()) }
        // Nothing at all isn't the same as no readings.
        val values = dto.values ?: return Result.failure(RingError.Query("the asleep signal is missing"))
        return Result.success(values.mapNotNull { it.toDomain() })
    }

    private fun AsleepSignalValueDto.toDomain(): AsleepSignal? =
        AsleepSignal(value ?: return null, count ?: 0, hrBpm, motionCount)
}
