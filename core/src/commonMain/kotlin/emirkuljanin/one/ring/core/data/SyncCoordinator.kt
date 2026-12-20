package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.SyncProgress
import emirkuljanin.one.ring.core.ble.RingTarget
import emirkuljanin.one.ring.core.ble.RingTransport
import emirkuljanin.one.ring.core.ble.TransportError
import emirkuljanin.one.ring.core.ble.toRingError
import emirkuljanin.one.ring.core.demo.DemoConnectedRing
import emirkuljanin.one.ring.core.security.KeyVault
import emirkuljanin.one.ring.core.settings.PairedRingStore
import emirkuljanin.one.ring.core.settings.SyncRecord
import emirkuljanin.one.ring.core.settings.SyncStatusStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
     * Runs one sync, or **joins** the one already running (a manual pull during a sync).
     * A background trigger during a sync returns `Skipped(Busy)` instead.
     */
    suspend fun syncNow(trigger: SyncTrigger): SyncOutcome
}

/**
 * [SyncCoordinator] over [RingCore] (docs/product.md → Sync).
 * - Demo mode: manual sync runs `DemoRingCore.sync` over [DemoConnectedRing], skipping the
 *   transport, the key and the paired check. Background sync is skipped.
 * - Otherwise: paired ring → key from [KeyVault] (local variable only) → connect → sync.
 * - Runs live in the app-scoped [scope], so leaving a screen doesn't cancel a sync.
 *
 * @param afterSync called after a successful sync, e.g. to refresh the summary.
 */
@OptIn(ExperimentalTime::class)
class DefaultSyncCoordinator(
    private val ringCore: RingCore,
    private val transport: RingTransport,
    private val keyVault: KeyVault,
    private val pairedRingStore: PairedRingStore,
    private val statusStore: SyncStatusStore,
    private val dbPath: String,
    private val isDemo: () -> Boolean,
    private val databaseExists: () -> Boolean,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val afterSync: suspend () -> Unit = {},
) : SyncCoordinator {
    private val _state = MutableStateFlow(SyncState())
    override val state: StateFlow<SyncState> = _state.asStateFlow()

    private val lock = Mutex()
    private var running: Deferred<SyncOutcome>? = null

    init {
        scope.launch { loadLastSyncAt() }
    }

    override suspend fun syncNow(trigger: SyncTrigger): SyncOutcome {
        val run = lock.withLock {
            val active = running?.takeIf { it.isActive }
            when {
                active == null -> scope.async { runSync(trigger) }.also { running = it }
                trigger == SyncTrigger.Background -> return SyncOutcome.Skipped(SyncOutcome.SkipReason.Busy)
                else -> active
            }
        }
        return run.await()
    }

    private suspend fun runSync(trigger: SyncTrigger): SyncOutcome {
        val outcome = try {
            attempt(trigger)
        } catch (e: CancellationException) {
            _state.update { it.copy(isSyncing = false, stage = null) }
            throw e
        }
        _state.update {
            it.copy(
                isSyncing = false,
                stage = null,
                lastOutcome = outcome,
                lastSyncAt = if (outcome is SyncOutcome.Success) clock.now() else it.lastSyncAt,
            )
        }
        recordQuietly(SyncRecord(clock.now(), trigger.name, outcome.describe()))
        if (outcome is SyncOutcome.Success) afterSync()
        return outcome
    }

    /** The record is for Diagnostics only: failing to write it must not fail the sync. */
    @Suppress("TooGenericExceptionCaught") // DataStore surfaces platform IO errors of several types
    private suspend fun recordQuietly(record: SyncRecord) {
        try {
            statusStore.record(record)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Nothing to do: the in-memory state already has the outcome.
        }
    }

    private suspend fun attempt(trigger: SyncTrigger): SyncOutcome = if (isDemo()) demoSync(trigger) else ringSync()

    /** Demo mode: no link, no key, no paired check. Background runs are skipped. */
    private suspend fun demoSync(trigger: SyncTrigger): SyncOutcome {
        if (trigger == SyncTrigger.Background) return SyncOutcome.Skipped(SyncOutcome.SkipReason.Demo)
        begin()
        val result = ringCore.sync(DemoConnectedRing, dbPath, keyHex = "", onProgress = ::onProgress)
        return SyncOutcome.Success(result.inserted, result.eventsSynced)
    }

    private suspend fun ringSync(): SyncOutcome {
        val paired = pairedRingStore.current() ?: return SyncOutcome.Skipped(SyncOutcome.SkipReason.NotPaired)
        begin()
        return try {
            // The key stays in this local variable: never in state, logs or errors.
            val key = keyVault.load(paired.serial) ?: return failed(RingError.NotPaired)
            transport.connect(RingTarget.Remembered).use { ring ->
                val result = ringCore.sync(ring, dbPath, key, ::onProgress)
                SyncOutcome.Success(result.inserted, result.eventsSynced)
            }
        } catch (e: TransportError) {
            failed(e.toRingError())
        } catch (e: RingError) {
            failed(e)
        }
    }

    private fun begin() {
        _state.update { it.copy(isSyncing = true, stage = SyncStage.Connecting, eventsSynced = 0) }
    }

    private fun onProgress(progress: SyncProgress) {
        val stage = SyncStage.fromTag(progress.stage) ?: return // free-text diagnostics
        _state.update { it.copy(stage = stage, eventsSynced = progress.eventsSynced) }
    }

    /** Whether retrying later can help: the link and storage hiccups yes, setup problems no. */
    private fun failed(error: RingError): SyncOutcome {
        if (error is RingError.Transport && error.kind == RingError.Transport.Kind.PermissionMissing) {
            return SyncOutcome.PermissionMissing
        }
        val retryable = when (error) {
            is RingError.Transport -> error.kind in RETRYABLE_LINK_ERRORS
            is RingError.Storage -> error.retryable
            is RingError.Interrupted, is RingError.Failed -> true
            is RingError.Query, is RingError.NotPaired, is RingError.NotBuiltYet -> false
        }
        return SyncOutcome.Failed(error, retryable)
    }

    /** "Last sync" survives restarts: it comes from the database (`quick_summary_json`). */
    private suspend fun loadLastSyncAt() {
        if (!isDemo() && !databaseExists()) return
        val unix = try {
            val json = JsonFormat.parseToJsonElement(ringCore.quickSummaryJson(dbPath))
            json.jsonObject["device"]?.jsonObject?.get("last_sync_unix")?.jsonPrimitive?.longOrNull
        } catch (e: CancellationException) {
            throw e
        } catch (_: IllegalArgumentException) { // malformed JSON or an unexpected shape
            null
        } catch (_: RingError) {
            null
        } ?: return
        _state.update { if (it.lastSyncAt == null) it.copy(lastSyncAt = Instant.fromEpochSeconds(unix)) else it }
    }

    private companion object {
        val RETRYABLE_LINK_ERRORS = setOf(
            RingError.Transport.Kind.NotFound,
            RingError.Transport.Kind.Timeout,
            RingError.Transport.Kind.Gatt,
        )
    }
}
