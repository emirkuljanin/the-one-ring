package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.data.dto.SummaryDto
import emirkuljanin.one.ring.core.demo.awaitKnown
import emirkuljanin.one.ring.core.domain.model.Person
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.settings.UserDetails
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/** What every screen that shows ring data observes. */
sealed interface SummaryState {
    data object Loading : SummaryState
    data class NoData(val reason: NoDataReason) : SummaryState

    /** [fromDemo] says which data source the nights came from: the demo switch may have moved on since. */
    data class Ready(
        val summary: Summary,
        val fromDemo: Boolean,
    ) : SummaryState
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
 * `AppContainer` loads it as soon as the data source is known, and again when that or the linked ring
 * changes. A sync and Retry refresh it too (health-data-and-scoring skill → Data path).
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
 *   just to read it.
 * @param demoMode which data source [ringCore] reads from, null until known. A load whose source was
 *   switched meanwhile is thrown away and repeated: made-up nights must never pass for real ones.
 * @param isPaired tells "nothing synced yet" from "not paired" while there is no database.
 * @param userDetails who the calories are for, or null to use upstream's default person.
 */
@OptIn(ExperimentalTime::class)
class DefaultSummaryRepository(
    private val ringCore: RingCore,
    private val dbPath: String,
    private val databaseExists: () -> Boolean,
    private val demoMode: StateFlow<Boolean?>,
    private val clock: Clock,
    private val timeZone: TimeZone,
    private val isPaired: suspend () -> Boolean = { false },
    private val userDetails: suspend () -> UserDetails? = { null },
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : SummaryRepository {
    private val _state = MutableStateFlow<SummaryState>(SummaryState.Loading)
    override val state: StateFlow<SummaryState> = _state.asStateFlow()

    private val lock = Mutex()
    private var shownFromDemo: Boolean? = null

    /** One load at a time, so an older one can't finish last and win. */
    override suspend fun refresh(): Result<Summary> = lock.withLock {
        val next = loadFromCurrentSource()
        _state.value = next
        when (next) {
            is SummaryState.Ready -> Result.success(next.summary)
            is SummaryState.Failed -> Result.failure(next.error)
            is SummaryState.NoData -> Result.failure(next.reason.toError())
            SummaryState.Loading -> error("a load never ends in Loading")
        }
    }

    private suspend fun loadFromCurrentSource(): SummaryState {
        while (true) {
            val demo = demoMode.awaitKnown()
            if (_state.value !is SummaryState.Ready || demo != shownFromDemo) _state.value = SummaryState.Loading
            shownFromDemo = demo
            val loaded = load(demo)
            if (demoMode.value == demo) return loaded
        }
    }

    private suspend fun load(demo: Boolean): SummaryState = try {
        read(demo)
    } catch (e: RingError) { // for example, settings that can't be read
        SummaryState.Failed(e)
    }

    private suspend fun read(demo: Boolean): SummaryState {
        if (!demo && !databaseExists()) {
            return SummaryState.NoData(if (isPaired()) NoDataReason.NotSynced else NoDataReason.NotPaired)
        }
        val now = clock.now()
        val person = userDetails()?.personIn(now.toLocalDateTime(timeZone).year)
        val json = ringCore.summaryJson(dbPath, timeZone.offsetHoursAt(now), person)
        return withContext(dispatcher) { decode(json, demo, person) }
    }

    /** Heavy: every night has about a thousand stage epochs. Call it on [dispatcher]. */
    private fun decode(json: String, demo: Boolean, person: Person?): SummaryState {
        val dto = try {
            JsonFormat.decodeFromString<SummaryDto>(json)
        } catch (_: IllegalArgumentException) { // SerializationException is an IllegalArgumentException
            // A fixed message: kotlinx messages quote the JSON input, which is health data.
            return SummaryState.Failed(RingError.Query(DECODE_FAILED))
        }
        val error = dto.error ?: return SummaryState.Ready(dto.toDomain(person), demo)
        return if (error.startsWith(NO_DECODED_EVENTS)) {
            SummaryState.NoData(NoDataReason.NotSynced)
        } else {
            SummaryState.Failed(error.toQueryError())
        }
    }

    private fun NoDataReason.toError(): RingError = when (this) {
        NoDataReason.NotPaired -> RingError.NotPaired
        NoDataReason.NotSynced -> RingError.Query("no data synced yet")
    }

    private companion object {
        /** Upstream's message for a missing or empty DB (oura-summary build_summary). */
        const val NO_DECODED_EVENTS = "no decoded events"
        const val DECODE_FAILED = "couldn't decode the summary"
    }
}
