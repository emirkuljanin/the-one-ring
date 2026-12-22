package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.data.HeartRateRepository
import emirkuljanin.one.ring.core.domain.model.HourHeartRate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

/** Test double for [HeartRateRepository]: answers with [result], and records the dates asked for. */
class FakeHeartRateRepository(var result: Result<List<HourHeartRate>> = Result.success(emptyList())) :
    HeartRateRepository {
    val dates = mutableListOf<LocalDate>()

    /** When set, [hours] waits for it even when cancelled, like a call into Rust. */
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun hours(date: LocalDate): Result<List<HourHeartRate>> {
        dates += date
        val answer = result
        gate?.let { withContext(NonCancellable) { it.await() } }
        return answer
    }
}
