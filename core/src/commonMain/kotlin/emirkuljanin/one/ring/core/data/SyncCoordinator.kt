package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.SyncProgress
import emirkuljanin.one.ring.core.ble.RingConnector
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.ble.toRingError
import emirkuljanin.one.ring.core.demo.DemoConnectedRing
import emirkuljanin.one.ring.core.demo.awaitKnown
import emirkuljanin.one.ring.core.log.Log
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.PairedRing
import emirkuljanin.one.ring.core.settings.PairedRingStore
import emirkuljanin.one.ring.core.settings.SyncRecord
import emirkuljanin.one.ring.core.settings.SyncStatusStore
import emirkuljanin.one.ring.core.settings.SyncTrigger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * The only thing that runs a sync (architecture skill → Sync ownership). ViewModels and
 * background workers call it; nothing else connects to the ring for sync.
 */
interface SyncCoordinator {
    val state: StateFlow<SyncState>

    /**
     * Runs one sync, or **joins** the one already running (a manual pull during a sync, or opening the app).
     * `Skipped(Busy)` comes back for a background trigger during a sync, and for any trigger while
     * another task (the connection test, pairing) holds the ring link.
     *
     * If opening the app joined a sync that then breaks off, one new sync follows, never more. The joined one may
     * be old: iOS can pause the app, and a sync with it, when it leaves the screen. The link is then gone when the
     * app comes back. [mayStartAgain] is asked right before that new sync: by then a screen that needs the ring
     * for itself may be open. If it says no, the outcome is that of the sync that broke off.
     *
     * Cancelling a caller from the app (leaving the screen) leaves the sync running. Cancelling a
     * **background** caller (its time is up, or the system stopped it) stops the sync too, unless
     * the app joined it: without its worker, nothing keeps the phone awake for it.
     */
    suspend fun syncNow(trigger: SyncTrigger, mayStartAgain: () -> Boolean = { true }): SyncOutcome
}

/**
 * [SyncCoordinator] over [RingCore] (docs/product.md → Sync).
 * - Demo mode: manual sync runs `DemoRingCore.sync` over [DemoConnectedRing], skipping the
 *   transport, the key and the paired check. A sync that nobody asked for is skipped.
 * - Otherwise: paired ring → key from [KeyVault] (local variable only) → connect → sync.
 * - Runs live in the app-scoped [scope], so leaving a screen doesn't cancel a sync.
 * - A run that nobody asked for (background, or opening the app) only uses an existing bond, so on Android it
 *   never brings up a pairing dialog. iOS doesn't tell apps about bonds: an iPhone that lost its bond may ask.
 *
 * @param afterSync called after a successful sync, e.g. to refresh the summary.
 * @param log gets the core's messages that aren't a known [SyncStage]. They could say anything: pass it `appLog`.
 * @param connector the transport behind the app-wide link gate (one link to the ring at a time).
 */
@Suppress("LongParameterList") // always passed by name
@OptIn(ExperimentalTime::class)
class DefaultSyncCoordinator(
    private val ringCore: RingCore,
    private val connector: RingConnector,
    private val keyVault: KeyVault,
    private val pairedRingStore: PairedRingStore,
    private val statusStore: SyncStatusStore,
    private val dbPath: String,
    private val demoMode: StateFlow<Boolean?>,
    private val databaseExists: () -> Boolean,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val log: Log,
    private val afterSync: suspend () -> Unit = {},
) : SyncCoordinator {
    private val _state = MutableStateFlow(SyncState())
    override val state: StateFlow<SyncState> = _state.asStateFlow()

    private val lock = Mutex()
    private var running: Run? = null

    /** One sync, started right away. */
    private inner class Run(private val trigger: SyncTrigger) {
        /** Whether the app (a manual pull, or opening it) joined it. Read and written under [lock]. */
        var joined = false

        /**
         * Only [await] cancels it, when its worker is gone. Without an outcome, it's recorded as stopped.
         * `ATOMIC`: a run cancelled before its first turn still enters the `try`, so it's recorded too.
         */
        @OptIn(DelicateCoroutinesApi::class)
        private val result: Deferred<SyncOutcome> = scope.async(start = CoroutineStart.ATOMIC) {
            try {
                ensureActive() // cancelled before it started: do nothing else
                runSync(trigger)
            } catch (e: CancellationException) {
                withContext(NonCancellable) { record(trigger, STOPPED) }
                throw e
            }
        }
        val isActive get() = result.isActive

        /** Waits for the outcome. If a background [caller] is cancelled, so is the run, unless the app joined it. */
        suspend fun await(caller: SyncTrigger): SyncOutcome = try {
            result.await()
        } catch (e: CancellationException) {
            if (caller == SyncTrigger.Background) {
                // Under the lock until the link is closed and a finished run has saved its result, so a
                // new sync can't start halfway through.
                withContext(NonCancellable) { lock.withLock { if (!joined) result.cancelAndJoin() } }
            }
            throw e
        }
    }

    init {
        // Runs once at the start, and again when "Demo data" is switched: the last sync and its result
        // belong to one data source.
        var source: Boolean? = null
        scope.launch {
            demoMode.filterNotNull().collectLatest { demo ->
                if (source != null && demo != source) {
                    _state.update { it.copy(lastOutcome = null, lastSyncAt = null) }
                }
                source = demo
                quietly { loadLastSyncAt() }
            }
        }
    }

    override suspend fun syncNow(trigger: SyncTrigger, mayStartAgain: () -> Boolean): SyncOutcome {
        var joins = false
        val run = lock.withLock {
            val before = running
            if (trigger == SyncTrigger.Background && before?.isActive == true) {
                null
            } else {
                joinOrStart(trigger).also { joins = it === before }
            }
        }
        if (run == null) {
            // Recorded for Diagnostics, but it doesn't replace the running sync's outcome in [state].
            val busy = SyncOutcome.Skipped(SyncOutcome.SkipReason.Busy)
            record(trigger, busy)
            return busy
        }
        val outcome = run.await(trigger)
        val brokeOff = joins && outcome is SyncOutcome.Failed && outcome.retryable
        if (!brokeOff || trigger != SyncTrigger.AppOpened) return outcome
        val next = lock.withLock { if (mayStartAgain()) joinOrStart(trigger) else null }
        return next?.await(trigger) ?: outcome
    }

    /** For the app, or when nothing is running. Call it under [lock]. */
    private fun joinOrStart(trigger: SyncTrigger): Run =
        running?.takeIf { it.isActive }?.also { it.joined = true } ?: Run(trigger).also { running = it }

    /**
     * Every run ends in a [SyncOutcome], never an exception (except cancellation): callers and
     * the UI only handle outcomes. The end of a run is **one** state update in `finally`, so the
     * spinner always stops (even after a JVM `Error`, such as a native library that fails to
     * load) and nobody sees "not syncing" next to the previous run's result.
     */
    @Suppress("TooGenericExceptionCaught") // the last line of defence: DataStore IO, platform runtime errors
    private suspend fun runSync(trigger: SyncTrigger): SyncOutcome {
        val startedInDemo = demoMode.awaitKnown()
        var outcome: SyncOutcome? = null
        try {
            outcome = try {
                if (startedInDemo) demoSync(trigger) else ringSync(trigger)
            } catch (e: CancellationException) {
                throw e
            } catch (e: RingError) {
                e.toSyncOutcome()
            } catch (e: Exception) {
                // A fixed message with the type only: an unexpected message could carry a path.
                SyncOutcome.Failed(RingError.Internal("unexpected error (${e::class.simpleName ?: "unknown"})"), false)
            }
        } finally {
            // null when cancelled or after an Error. Both, and a busy link, keep the previous result.
            // So does a run whose data source was switched meanwhile: its result is about the other one.
            val done = outcome
                ?.takeUnless { it == SyncOutcome.Skipped(SyncOutcome.SkipReason.Busy) }
                ?.takeIf { startedInDemo == demoMode.value }
            _state.update {
                it.copy(
                    isSyncing = false,
                    stage = null,
                    lastOutcome = done ?: it.lastOutcome,
                    lastSyncAt = if (done is SyncOutcome.Success) clock.now() else it.lastSyncAt,
                )
            }
        }
        val result = checkNotNull(outcome) // set: the try completed normally
        // Stopping the worker now can't undo the sync: record how it ended, and show the new data.
        withContext(NonCancellable) {
            record(trigger, result, ringSynced = !startedInDemo && result is SyncOutcome.Success)
            if (result is SyncOutcome.Success) quietly { afterSync() }
        }
        return result
    }

    /** For Diagnostics and [OpenSync]. Failing to write it must not fail the sync. */
    private suspend fun record(trigger: SyncTrigger, outcome: SyncOutcome, ringSynced: Boolean = false) =
        quietly { statusStore.record(SyncRecord(clock.now(), trigger, outcome.toRunResult(), ringSynced)) }

    /** Demo mode: no link, no key, no paired check. Only for someone who asked for a sync. */
    private suspend fun demoSync(trigger: SyncTrigger): SyncOutcome {
        if (trigger != SyncTrigger.Manual) return SyncOutcome.Skipped(SyncOutcome.SkipReason.Demo)
        begin()
        val result = ringCore.sync(DemoConnectedRing, dbPath, keyHex = "", onProgress = ::onProgress)
        return SyncOutcome.Success(result.inserted, result.eventsSynced)
    }

    private suspend fun ringSync(trigger: SyncTrigger): SyncOutcome {
        val paired = pairedRingStore.read().ring ?: return SyncOutcome.Skipped(SyncOutcome.SkipReason.NotPaired)
        // A connection test (or pairing) holds the ring: say busy without flashing the spinner.
        // The gate inside withRing still decides; this only avoids the flicker in the common case.
        if (connector.isBusy) return SyncOutcome.Skipped(SyncOutcome.SkipReason.Busy)
        begin()
        return syncWithKey(paired, trigger)
    }

    private suspend fun syncWithKey(paired: PairedRing, trigger: SyncTrigger): SyncOutcome {
        // The key stays in this local variable: never in state, logs or errors. An unreadable key is
        // a setup problem (import it again); a key store that didn't respond is worth retrying.
        val key = try {
            keyVault.load(paired.serial)
        } catch (e: RingError.Interrupted) {
            return SyncOutcome.Failed(e, retryable = true)
        } catch (e: RingError) {
            return SyncOutcome.Failed(e, retryable = false)
        } ?: return SyncOutcome.Failed(RingError.NotPaired, retryable = false)
        // Only someone who asked for the sync expects a pairing dialog (Android; iOS can't tell).
        val target = RingTarget.Remembered(paired.peripheralId, bondedOnly = trigger != SyncTrigger.Manual)
        // A person shouldn't wait long for a ring that's away. A background run can, until the app joins it.
        val isPatient = suspend { trigger == SyncTrigger.Background && lock.withLock { running?.joined == false } }
        return try {
            // One link at a time: a connection test (or pairing) holding the ring makes this run busy.
            connector.withRing(target, isPatient) { ring ->
                val result = ringCore.sync(ring, dbPath, key, ::onProgress)
                quietly { pairedRingStore.saveMeasurements(paired.serial, result.measurements) }
                quietly { pairedRingStore.saveStepData(paired.serial, result.stepDataOn) }
                SyncOutcome.Success(result.inserted, result.eventsSynced)
            } ?: SyncOutcome.Skipped(SyncOutcome.SkipReason.Busy)
        } catch (e: TransportError) {
            e.toRingError().toSyncOutcome()
        } catch (e: RingError) {
            e.toSyncOutcome()
        }
    }

    private fun begin() {
        _state.update { it.copy(isSyncing = true, stage = SyncStage.Connecting, eventsSynced = 0) }
    }

    private fun onProgress(progress: SyncProgress) {
        val stage = SyncStage.fromTag(progress.stage)
        // Free text, such as "clock sent: …", or a stage that this app doesn't know yet.
        if (stage == null) {
            log.debug("sync", progress.stage)
            return
        }
        _state.update { it.copy(stage = stage, eventsSynced = progress.eventsSynced) }
    }

    /** "Last sync" survives restarts: it comes from the database (`quick_summary_json`). */
    // Best-effort (called through `quietly`): any failure just leaves "Last sync" unknown.
    private suspend fun loadLastSyncAt() {
        if (demoMode.value != true && !databaseExists()) return
        val unix = try {
            val json = JsonFormat.parseToJsonElement(ringCore.quickSummaryJson(dbPath))
            json.jsonObject["device"]?.jsonObject?.get("last_sync_unix")?.jsonPrimitive?.longOrNull
        } catch (_: IllegalArgumentException) { // malformed JSON or an unexpected shape
            null
        } ?: return
        _state.update { if (it.lastSyncAt == null) it.copy(lastSyncAt = Instant.fromEpochSeconds(unix)) else it }
    }

    private companion object {
        /** A background run whose worker ended first. Worth a retry: a sync resumes where it stopped. */
        val STOPPED = SyncOutcome.Failed(
            RingError.Interrupted("the background sync was stopped before it finished"),
            retryable = true,
        )
    }
}
