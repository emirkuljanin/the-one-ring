package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.demo.awaitKnown
import emirkuljanin.one.ring.core.settings.RingSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Syncs by itself when the app is opened (docs/product.md → Sync), through the shared [SyncCoordinator].
 * It does nothing, and records nothing, with demo data, without a paired ring, or right after another sync.
 *
 * @param lastRingSyncAt `SyncStatusStore.lastRingSyncAt`. A sync that broke off doesn't count: opening the app
 *   picks it up again.
 * @param scope app-scoped, so the sync outlives the screen, like every other one.
 */
@OptIn(ExperimentalTime::class)
class OpenSync(
    private val syncCoordinator: SyncCoordinator,
    private val demoMode: StateFlow<Boolean?>,
    private val ringSettings: Flow<RingSettings>,
    private val lastRingSyncAt: Flow<Instant?>,
    private val clock: Clock,
    private val scope: CoroutineScope,
) {
    private val lock = Mutex()
    private var lastTry: Instant? = null

    /** The app was started, or came back to the front. Turning the phone may call it too. */
    fun onAppOpened() {
        scope.launch { if (isDue()) sync() }
    }

    /**
     * The sync it joins may be an old one: iOS pauses the app, and with it a sync, soon after the phone is locked.
     * When the app comes back, that sync finds its link gone and fails. Then one new sync is due, never more.
     */
    private suspend fun sync() {
        val joins = syncCoordinator.state.value.isSyncing
        val outcome = syncCoordinator.syncNow(SyncTrigger.AppOpened)
        if (joins && outcome is SyncOutcome.Failed && outcome.retryable) syncCoordinator.syncNow(SyncTrigger.AppOpened)
    }

    private suspend fun isDue(): Boolean {
        if (demoMode.awaitKnown() || ringSettings.first().ring == null) return false
        val lastSync = lastRingSyncAt.first()
        return lock.withLock {
            val now = clock.now()
            val isDue = !now.isSoonAfter(lastSync, SYNC_AGAIN_AFTER) && !now.isSoonAfter(lastTry, TRY_AGAIN_AFTER)
            if (isDue) lastTry = now
            isDue
        }
    }

    /** False for a time ahead of the clock: one of the two is wrong, and a sync sorts that out. */
    private fun Instant.isSoonAfter(earlier: Instant?, limit: Duration): Boolean =
        earlier != null && this - earlier in Duration.ZERO..<limit

    companion object {
        /** A sync that worked, whoever asked for it, is good for this long. */
        val SYNC_AGAIN_AFTER = 15.minutes

        /** After a try that failed (the ring was out of reach, say), so turning the phone doesn't start another. */
        val TRY_AGAIN_AFTER = 1.minutes
    }
}
