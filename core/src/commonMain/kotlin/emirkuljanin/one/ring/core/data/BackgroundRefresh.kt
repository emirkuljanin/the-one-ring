package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.settings.BackgroundWakeStore
import emirkuljanin.one.ring.core.settings.SyncTrigger
import emirkuljanin.one.ring.core.settings.WakeAnswer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Background sync on iOS (docs/product.md → Background sync): what one run does, and when to ask for the next one.
 * Android has WorkManager for this. iOS runs a request once, about when it likes, so every run asks for another.
 * The iOS side is `IosBackgroundSync.kt` in `:composeApp`; this part is shared code so that it can be tested.
 *
 * @param lastRingSyncAt `SyncStatusStore.lastRingSyncAt`.
 * @param planReminders `ReminderPlanner.planNow`: iOS pauses the app right after a run, maybe before the usual plan.
 * @param askFor asks iOS for a run, not before this long from now, and returns its answer. It replaces the request
 *   before it.
 * @param wakes keeps what iOS answered and when it started a run, for Diagnostics. The second request after a run that
 *   failed or was ended isn't kept: iOS is closing the app then.
 */
@OptIn(ExperimentalTime::class)
class BackgroundRefresh(
    private val syncCoordinator: SyncCoordinator,
    private val lastRingSyncAt: Flow<Instant?>,
    private val planReminders: suspend () -> Unit,
    private val askFor: (Duration) -> WakeAnswer,
    private val wakes: BackgroundWakeStore,
    private val clock: Clock,
) {
    /**
     * One run. Cancel it when iOS ends its time: the sync then stops, and a later one goes on from there.
     *
     * @return whether it went well, for iOS.
     */
    suspend fun run(): Boolean {
        val answer = askFor(NEXT_AFTER) // first, in case iOS ends the app before this is over
        var trySoon = true
        try {
            wakes.woken(clock.now())
            wakes.asked(clock.now(), answer)
            val outcome = syncWhenFree()
            trySoon = outcome is SyncOutcome.Failed && outcome.retryable
            planReminders()
            return outcome is SyncOutcome.Success || outcome is SyncOutcome.Skipped
        } finally {
            if (trySoon) askFor(AGAIN_AFTER)
        }
    }

    /**
     * A sync that iOS paused together with the app still counts as running when a run wakes it up, and then fails:
     * its link is gone. So a busy ring is worth a wait here. The time iOS gives is the limit.
     */
    private suspend fun syncWhenFree(): SyncOutcome {
        while (true) {
            val outcome = syncCoordinator.syncNow(SyncTrigger.Background)
            if (outcome != SyncOutcome.Skipped(SyncOutcome.SkipReason.Busy)) return outcome
            delay(BUSY_WAIT) // the connection test or pairing may have the ring: the state doesn't show those
            syncCoordinator.state.first { !it.isSyncing }
        }
    }

    /** The app left the screen. Counts from the last sync that worked, so one that broke off gets another try soon. */
    suspend fun onAppLeft() {
        val lastSync = lastRingSyncAt.first()
        val wait = if (lastSync == null) AGAIN_AFTER else lastSync + NEXT_AFTER - clock.now()
        val answer = askFor(wait.coerceIn(AGAIN_AFTER, NEXT_AFTER))
        wakes.asked(clock.now(), answer)
    }

    companion object {
        /** After a run, or a sync that worked. Android's earliest is the same: 4 hours, less an hour of leeway. */
        val NEXT_AFTER = 3.hours

        /** After a run that failed but may work later, or that iOS ended. */
        val AGAIN_AFTER = 30.minutes

        private val BUSY_WAIT = 2.seconds
    }
}
