package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.data.HeartRateRepository
import emirkuljanin.one.ring.core.domain.model.HourHeartRate
import kotlinx.datetime.LocalDate

/** Test double for [HeartRateRepository]: answers with [result], and records the dates asked for. */
class FakeHeartRateRepository(var result: Result<List<HourHeartRate>> = Result.success(emptyList())) :
    HeartRateRepository {
    val dates = mutableListOf<LocalDate>()

    override suspend fun hours(date: LocalDate): Result<List<HourHeartRate>> {
        dates += date
        return result
    }
}
