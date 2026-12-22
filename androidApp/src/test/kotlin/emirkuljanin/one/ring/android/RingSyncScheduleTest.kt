package emirkuljanin.one.ring.android

import android.app.Application
import androidx.work.BackoffPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** The `ring-sync` schedule (docs/product.md → Background sync), in WorkManager's own test database. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class RingSyncScheduleTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val workManager by lazy { WorkManager.getInstance(app) }

    @Before
    fun setUp() = WorkManagerTestInitHelper.initializeTestWorkManager(app)

    private fun scheduled(): WorkInfo =
        workManager.getWorkInfosForUniqueWork("ring-sync").get(5, TimeUnit.SECONDS).single()

    @Test
    fun runsAboutEveryFourHoursWhenTheBatteryIsNotLow() {
        RingSyncSchedule.enqueue(workManager)

        val work = scheduled()
        assertEquals(WorkInfo.State.ENQUEUED, work.state)
        assertEquals(TimeUnit.HOURS.toMillis(4), work.periodicityInfo?.repeatIntervalMillis)
        assertEquals(TimeUnit.HOURS.toMillis(1), work.periodicityInfo?.flexIntervalMillis)
        assertTrue(work.constraints.requiresBatteryNotLow())
        assertFalse("a charging phone isn't required", work.constraints.requiresCharging())
    }

    @Test
    fun startingTheAppAgainKeepsOneScheduleAndItsNextRun() {
        RingSyncSchedule.enqueue(workManager)
        val first = scheduled()

        RingSyncSchedule.enqueue(workManager)

        val second = scheduled()
        assertEquals(first.id, second.id)
        assertEquals(
            "opening the app must not push the sync back",
            first.nextScheduleTimeMillis,
            second.nextScheduleTimeMillis,
        )
    }

    @Test
    fun retriesBackOffExponentiallyFromTenMinutes() {
        val spec = RingSyncSchedule.request().workSpec

        assertEquals(BackoffPolicy.EXPONENTIAL, spec.backoffPolicy)
        assertEquals(TimeUnit.MINUTES.toMillis(10), spec.backoffDelayDuration)
        assertEquals(RingSyncWorker::class.java.name, spec.workerClassName)
    }
}
