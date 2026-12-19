package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.dto.SummaryDto
import emirkuljanin.one.ring.core.domain.model.Summary
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.offsetAt
import kotlinx.serialization.SerializationException
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** What every screen that shows ring data observes. */
sealed interface SummaryState {
    data object Loading : SummaryState
    data class NoData(val reason: NoDataReason) : SummaryState
    data class Ready(val summary: Summary) : SummaryState
    data class Failed(val error: RingError) : SummaryState
}

enum class NoDataReason {
    /** No ring is paired yet, so there's no database. */
    NotPaired,

    /** A ring is paired, but nothing has been synced yet. */
    NotSynced,
}

/**
 * The single source of the decoded summary. All screens share one decode through [state].
 * It refreshes when a screen first needs it, after a sync, and on Retry
 * (health-data-and-scoring skill → Data path).
 */
interface SummaryRepository {
    val state: StateFlow<SummaryState>

    /** Re-reads the summary from Rust and updates [state]. */
    suspend fun refresh(): Result<Summary>
}

/**
 * [SummaryRepository] over [RingCore.summaryJson].
 *
 * @param databaseExists whether `dbPath` holds a synced database. Checking it first means a
 *   fresh install shows "not paired" instead of an error, and Rust never creates an empty DB
 *   just to read it. Demo mode passes `{ true }`.
 */
@OptIn(ExperimentalTime::class)
class DefaultSummaryRepository(
    private val ringCore: RingCore,
    private val dbPath: String,
    private val databaseExists: () -> Boolean,
    private val clock: Clock,
    private val timeZone: TimeZone,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : SummaryRepository {
    private val _state = MutableStateFlow<SummaryState>(SummaryState.Loading)
    override val state: StateFlow<SummaryState> = _state.asStateFlow()

    override suspend fun refresh(): Result<Summary> {
        if (_state.value !is SummaryState.Ready) _state.value = SummaryState.Loading
        if (!databaseExists()) {
            _state.value = SummaryState.NoData(NoDataReason.NotPaired)
            return Result.failure(RingError.NotPaired)
        }
        val offsetHours = timeZone.offsetAt(clock.now()).totalSeconds / 3600.0
        val json = ringCore.summaryJson(dbPath, offsetHours)
        val dto = try {
            withContext(dispatcher) { JsonFormat.decodeFromString<SummaryDto>(json) }
        } catch (e: SerializationException) {
            return fail(RingError.Query("couldn't decode the summary: ${e.message?.take(120)}"))
        } catch (e: IllegalArgumentException) {
            return fail(RingError.Query("couldn't decode the summary: ${e.message?.take(120)}"))
        }
        dto.error?.let { message ->
            if (message.startsWith(NO_DECODED_EVENTS)) {
                _state.value = SummaryState.NoData(NoDataReason.NotSynced)
                return Result.failure(RingError.Query("no data synced yet"))
            }
            // Upstream errors can include the DB path, so keep only the first clause.
            return fail(RingError.Query(message.substringBefore(" in /").substringBefore(" — ").take(160)))
        }
        val summary = dto.toDomain()
        _state.value = SummaryState.Ready(summary)
        return Result.success(summary)
    }

    private fun fail(error: RingError): Result<Summary> {
        _state.value = SummaryState.Failed(error)
        return Result.failure(error)
    }

    private companion object {
        /** Upstream's message for a missing or empty DB (oura-summary build_summary). */
        const val NO_DECODED_EVENTS = "no decoded events"
    }
}
