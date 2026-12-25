package emirkuljanin.one.ring.core.testing

import emirkuljanin.one.ring.core.data.AsleepSignalRepository
import emirkuljanin.one.ring.core.domain.model.AsleepSignal
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Test double for [AsleepSignalRepository]: answers with [result], and counts how often it was asked. */
class FakeAsleepSignalRepository(var result: Result<List<AsleepSignal>> = Result.success(emptyList())) :
    AsleepSignalRepository {
    var calls = 0
        private set

    /** When set, [counts] waits for it even when cancelled, like a call into Rust. */
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun counts(): Result<List<AsleepSignal>> {
        calls++
        val answer = result
        gate?.let { withContext(NonCancellable) { it.await() } }
        return answer
    }
}
