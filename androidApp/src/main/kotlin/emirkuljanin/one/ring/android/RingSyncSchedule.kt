package emirkuljanin.one.ring.android

import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.toJavaDuration

/** When the background sync runs (docs/product.md → Background sync). */
internal object RingSyncSchedule {
    const val WORK_NAME = "ring-sync"
    val INTERVAL = 4.hours
    val FLEX = 1.hours

    /** Doubles with every retry: 10, 20, then 40 minutes, so the ring can come back into range. */
    val FIRST_BACKOFF = 10.minutes

    /**
     * How long one run goes on trying to reach the ring. In a phone that lies still, Android lets jobs run only in
     * short breaks that can be hours apart, and a retry 10 minutes later misses the break.
     */
    val CONNECT_PATIENCE = 2.minutes

    /**
     * Always schedules: each run decides for itself whether there's anything to do. UPDATE keeps the
     * time of the next run and the retry count, so opening the app never pushes a sync back.
     */
    fun enqueue(workManager: WorkManager) {
        workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request())
    }

    fun request(): PeriodicWorkRequest =
        PeriodicWorkRequestBuilder<RingSyncWorker>(INTERVAL.toJavaDuration(), FLEX.toJavaDuration())
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, FIRST_BACKOFF.toJavaDuration())
            .build()
}
