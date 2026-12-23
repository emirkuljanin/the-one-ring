package emirkuljanin.one.ring.android

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker.Result
import androidx.work.WorkerParameters
import emirkuljanin.one.ring.core.data.SyncCoordinator
import emirkuljanin.one.ring.core.data.SyncOutcome
import emirkuljanin.one.ring.core.settings.SyncTrigger
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes

/**
 * Background sync (docs/product.md → Background sync). It only asks the app-scoped [SyncCoordinator] for
 * a sync and tells WorkManager whether to try again: waiting for the settings, skipping in demo mode or
 * without a paired ring, and recording the outcome all happen in the coordinator.
 *
 * WorkManager creates it by class name, so it can't take constructor parameters of ours.
 */
class RingSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as OneRingApplication).container
        return backgroundSync(container.syncCoordinator, runAttemptCount)
    }
}

/** Under WorkManager's own 10-minute limit, so there's time left to close the link. */
internal val RUN_TIMEOUT = 8.minutes

/** Retries after the first run of a period. After that the sync waits for the next period. */
internal const val MAX_RETRIES = 3

/** One run. When the time is up, the coordinator stops the sync and records it before this returns. */
internal suspend fun backgroundSync(sync: SyncCoordinator, runAttemptCount: Int): Result {
    val outcome = withTimeoutOrNull(RUN_TIMEOUT) { sync.syncNow(SyncTrigger.Background) }
    return workResult(outcome, runAttemptCount)
}

/**
 * What WorkManager does next. For periodic work, success and failure both mean "wait for the next
 * period"; only retry comes back earlier.
 *
 * @param outcome null when the run took longer than [RUN_TIMEOUT]: worth a retry, because a sync resumes.
 * @param runAttemptCount 0 on the first run of a period, then one more for each retry.
 */
internal fun workResult(outcome: SyncOutcome?, runAttemptCount: Int): Result = when (outcome) {
    is SyncOutcome.Success, is SyncOutcome.Skipped -> Result.success()
    SyncOutcome.PermissionMissing -> Result.failure()
    is SyncOutcome.Failed -> retryOrFail(outcome.retryable, runAttemptCount)
    null -> retryOrFail(retryable = true, runAttemptCount)
}

private fun retryOrFail(retryable: Boolean, runAttemptCount: Int): Result =
    if (retryable && runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
