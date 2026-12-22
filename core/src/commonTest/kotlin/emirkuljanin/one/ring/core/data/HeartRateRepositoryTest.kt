package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.demo.SyntheticHeartRate
import emirkuljanin.one.ring.core.domain.model.HourHeartRate
import emirkuljanin.one.ring.core.testing.FakeRingCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
class HeartRateRepositoryTest {
    private val today = LocalDate(2026, 12, 18)

    private suspend fun hours(json: String) = DefaultHeartRateRepository(
        FakeRingCore(hourlyHr = json),
        dbPath = "/fake/ring.db",
        clock = Clock.System,
        timeZone = TimeZone.UTC,
        dispatcher = Dispatchers.Unconfined,
    ).hours(today)

    @Test
    fun keepsTheHoursOfThatDayInOrder() = runTest {
        val json = """{"tz_offset":1.0,"hours":[
            {"unix":1,"ymd":"2026-12-17","hour":23,"low":48.0,"high":60.0,"median":52.0},
            {"unix":3,"ymd":"2026-12-18","hour":9,"low":61.0,"high":88.0,"median":70.0,"count":812},
            {"unix":2,"ymd":"2026-12-18","hour":0,"low":47,"high":58,"median":51},
            {"ymd":"2026-12-18","hour":10,"low":null,"high":80.0,"median":70.0}
        ],"latest":null}"""

        assertEquals(
            listOf(HourHeartRate(0, 47.0, 58.0, 51.0), HourHeartRate(9, 61.0, 88.0, 70.0)),
            hours(json).getOrThrow(),
        )
    }

    @Test
    fun errorsNeverShowTheDatabasePathOrTheData() = runTest {
        val upstream =
            assertIs<RingError.Query>(hours("""{"error":"opening DB in /data/user/ring.db"}""").exceptionOrNull())
        assertEquals("opening DB", upstream.message)

        val garbled = assertIs<RingError.Query>(hours("""{"hours":[{"low":"fifty"}]}""").exceptionOrNull())
        assertFalse("fifty" in garbled.message.orEmpty())
    }

    @Test
    fun demoDataCoversTodayUpToNow() = runTest {
        val demo = hours(SyntheticHeartRate.json(LocalDateTime(today, LocalTime(14, 30)))).getOrThrow()

        assertEquals((0..14) - 11, demo.map { it.hour })
        assertTrue(demo.all { it.lowBpm < it.medianBpm && it.medianBpm < it.highBpm })
    }

    @Test
    fun asksForTwoDaysInLocalTime() = runTest {
        val core = FakeRingCore()
        DefaultHeartRateRepository(
            core,
            dbPath = "/fake/ring.db",
            clock = Clock.System,
            timeZone = UtcOffset(hours = 5, minutes = 30).asTimeZone(),
            dispatcher = Dispatchers.Unconfined,
        ).hours(today)

        assertEquals(Triple("/fake/ring.db", 5.5, 2), core.hourlyHrCalls.single())
    }
}
