package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingCore
import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.domain.model.Hypnogram
import emirkuljanin.one.ring.core.domain.model.Person
import emirkuljanin.one.ring.core.domain.model.Sex
import emirkuljanin.one.ring.core.domain.model.SleepStage
import emirkuljanin.one.ring.core.domain.model.StageMinutes
import emirkuljanin.one.ring.core.settings.UserDetails
import emirkuljanin.one.ring.core.testing.FIXTURE_TODAY
import emirkuljanin.one.ring.core.testing.FakeRingCore
import emirkuljanin.one.ring.core.testing.syntheticSummaryJson
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.datetime.toInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalTime::class)
class SummaryRepositoryTest {
    private val zone: TimeZone = TimeZone.UTC
    private val fixedClock = object : Clock {
        override fun now(): Instant = LocalDateTime(FIXTURE_TODAY, LocalTime(9, 0)).toInstant(zone)
    }

    private var paired = false
    private var details: UserDetails? = null
    private val demoMode = MutableStateFlow<Boolean?>(false)

    private fun repo(core: RingCore, dbExists: Boolean = true, timeZone: TimeZone = zone) = DefaultSummaryRepository(
        ringCore = core,
        dbPath = "/data/ring.db",
        databaseExists = { dbExists },
        demoMode = demoMode,
        clock = fixedClock,
        timeZone = timeZone,
        isPaired = { paired },
        userDetails = { details },
        dispatcher = Dispatchers.Unconfined,
    )

    @Test
    fun decodesSyntheticSummaryIntoMainSleeps() = runTest {
        val core = FakeRingCore(summary = syntheticSummaryJson(nights = 30))
        val repository = repo(core)

        val summary = repository.refresh().getOrThrow()

        assertEquals(false, assertIs<SummaryState.Ready>(repository.state.value).fromDemo)
        assertEquals(29, summary.mainSleeps.size, "30 nights minus the generated gap 17 days ago")
        assertEquals(FIXTURE_TODAY, summary.lastNight?.wakeDate)
        assertTrue(summary.nights.size > summary.mainSleeps.size, "naps are kept but aren't main sleeps")
    }

    @Test
    fun asksForTheUsersCaloriesOnceTheirDetailsAreKnown() = runTest {
        val core = FakeRingCore()
        repo(core).refresh()
        assertEquals(null, core.lastPerson)

        details = UserDetails(Sex.Female, birthYear = 1985, weightKg = 62.5)
        repo(core).refresh()
        assertEquals(Person(Sex.Female, ageYears = 41, weightKg = 62.5), core.lastPerson)
    }

    @Test
    fun decodesStagesOnTheirOwnTimeAxis() = runTest {
        // Synthetic. The float start, the unknown code 0 and the nulls all occur upstream.
        val json = """{"nights":[
            {"wake_ymd":"2026-12-16","start_unix":1000,"end_unix":20200,"in_bed_h":5.3,
             "deep_pct":20,"light_pct":50,"rem_pct":20,"wake_pct":10,"stages_full":null,"stages_t0_unix":null},
            {"wake_ymd":"2026-12-17","start_unix":2000,"in_bed_h":6.0,"deep_pct":null,"stages_full":[4,0,2]},
            {"wake_ymd":"2026-12-18","start_unix":3010,"in_bed_h":7.0,"stages_full":[1,1,3],"stages_t0_unix":2999.6}
        ]}"""

        val (sharesOnly, noOwnStart, full) = repo(FakeRingCore(summary = json)).refresh().getOrThrow().mainSleeps

        assertEquals(null, sharesOnly.hypnogram)
        assertEquals(StageMinutes(deep = 64.0, light = 160.0, rem = 64.0, awake = 32.0), sharesOnly.stageMinutes)
        assertEquals(Hypnogram(2000, listOf(SleepStage.Awake, null, SleepStage.Light)), noOwnStart.hypnogram)
        assertEquals(Hypnogram(3000, listOf(SleepStage.Deep, SleepStage.Deep, SleepStage.Rem)), full.hypnogram)
        assertEquals(StageMinutes(deep = 1.0, light = 0.0, rem = 0.5, awake = 0.0), full.stageMinutes)
    }

    @Test
    fun onlyStagesFromTheSignalsAreAnEstimate() = runTest {
        val sources = listOf("\"ring\"", "\"nssa\"", "\"signals\"", "null")
        val nights = sources.mapIndexed { i, source ->
            """{"wake_ymd":"2026-12-1${i + 1}","in_bed_h":7.0,"stages_full":[1],"staging_source":$source}"""
        }

        val summary = repo(FakeRingCore(summary = """{"nights":$nights}""")).refresh().getOrThrow()

        assertEquals(listOf(false, false, true, false), summary.mainSleeps.map { it.stagesEstimated })
    }

    @Test
    fun unreadableSettingsAreAnErrorNotACrash() = runTest {
        val repository = DefaultSummaryRepository(
            ringCore = FakeRingCore(),
            dbPath = "/data/ring.db",
            databaseExists = { false },
            demoMode = demoMode,
            clock = fixedClock,
            timeZone = zone,
            isPaired = { throw RingError.Internal("settings") },
        )

        assertTrue(repository.refresh().isFailure)
        assertIs<SummaryState.Failed>(repository.state.value)
    }

    @Test
    fun nothingLoadsUntilTheSettingsAreRead() = runTest {
        demoMode.value = null
        val repository = repo(FakeRingCore(summary = syntheticSummaryJson(nights = 5)))
        val refresh = launch { repository.refresh() }
        runCurrent()
        assertEquals(SummaryState.Loading, repository.state.value)

        demoMode.value = true
        refresh.join()

        assertEquals(true, assertIs<SummaryState.Ready>(repository.state.value).fromDemo)
    }

    /** A slow demo load that ends after demo mode went off must not put made-up nights on screen. */
    @Test
    fun aLoadFromTheOldDataSourceIsThrownAway() = runTest {
        demoMode.value = true
        val gate = CompletableDeferred<Unit>()
        val fake = FakeRingCore(summary = syntheticSummaryJson(nights = 5))
        val slow = object : RingCore by fake {
            override suspend fun summaryJson(dbPath: String, tzOffsetHours: Double, person: Person?): String {
                gate.await()
                return fake.summaryJson(dbPath, tzOffsetHours, person)
            }
        }
        val repository = repo(slow, dbExists = false)
        val shown = mutableListOf<SummaryState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repository.state.collect { shown += it } }
        val demoLoad = launch { repository.refresh() }
        runCurrent()

        demoMode.value = false
        val realLoad = launch { repository.refresh() }
        runCurrent()
        gate.complete(Unit)
        joinAll(demoLoad, realLoad)

        assertEquals(SummaryState.NoData(NoDataReason.NotPaired), repository.state.value)
        assertTrue(shown.none { it is SummaryState.Ready }, "made-up nights were on screen")
    }

    @Test
    fun missingDatabaseOnAPairedPhoneIsNotSyncedYet() = runTest {
        paired = true
        val repository = repo(FakeRingCore(), dbExists = false)

        repository.refresh()

        assertEquals(SummaryState.NoData(NoDataReason.NotSynced), repository.state.value)
    }

    @Test
    fun missingDatabaseIsNotPairedNotAnError() = runTest {
        val core = FakeRingCore()
        val repository = repo(core, dbExists = false)

        val result = repository.refresh()

        assertIs<RingError.NotPaired>(result.exceptionOrNull())

        assertEquals(SummaryState.NoData(NoDataReason.NotPaired), repository.state.value)
        assertTrue(core.summaryCalls.isEmpty(), "Rust must not be asked to open a missing DB")
    }

    @Test
    fun upstreamNoDecodedEventsIsNotSynced() = runTest {
        val core = FakeRingCore(summary = """{"error":"no decoded events in /data/ring.db — run oura sync first"}""")
        val repository = repo(core)

        val result = repository.refresh()

        assertEquals("no data synced yet", assertIs<RingError.Query>(result.exceptionOrNull()).message)

        assertEquals(SummaryState.NoData(NoDataReason.NotSynced), repository.state.value)
    }

    @Test
    fun otherErrorsFailWithoutLeakingThePath() = runTest {
        val path = "/data/user/0/emirkuljanin.one.ring/files/ring.db"
        val core = FakeRingCore(summary = """{"error":"database is locked in $path"}""")
        val repository = repo(core)

        val result = repository.refresh()

        val failed = assertIs<SummaryState.Failed>(repository.state.value)
        assertEquals(failed.error, result.exceptionOrNull())
        assertIs<RingError.Query>(failed.error)
        assertTrue("/data/" !in failed.error.message.orEmpty(), failed.error.message)
    }

    @Test
    fun brokenJsonFailsWithoutQuotingTheInput() = runTest {
        val input = """{"nights":[{"wake_ymd":"2026-12-18","in_bed_h":"seven point five"}]}"""
        val repository = repo(FakeRingCore(summary = input))

        val result = repository.refresh()

        val failed = assertIs<SummaryState.Failed>(repository.state.value)
        assertEquals("couldn't decode the summary", failed.error.message)
        assertEquals(failed.error, result.exceptionOrNull())
        assertTrue("seven" !in failed.error.message.orEmpty(), "the JSON input must not reach the UI")
    }

    @Test
    fun unknownKeysAndMissingFieldsAreTolerated() = runTest {
        val json = """{"brand_new":1,"nights":[""" +
            """{"wake_ymd":"2026-12-18","in_bed_h":7.5,"future":{"x":1}},{"in_bed_h":8}]}"""
        val core = FakeRingCore(summary = json)
        val summary = repo(core).refresh().getOrThrow()

        assertEquals(1, summary.nights.size, "a night without a wake date is dropped")
        assertEquals(null, summary.lastNight?.restingHrBpm)
    }

    @Test
    fun passesFractionalTimeZoneOffsets() = runTest {
        val core = FakeRingCore()
        repo(core, timeZone = UtcOffset(hours = 5, minutes = 30).asTimeZone()).refresh()

        assertEquals(5.5, core.summaryCalls.single().second)
    }
}
