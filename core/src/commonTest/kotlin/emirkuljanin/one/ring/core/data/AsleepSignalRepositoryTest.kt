package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.RingError
import emirkuljanin.one.ring.core.demo.SyntheticAsleepSignal
import emirkuljanin.one.ring.core.domain.model.AsleepSignal
import emirkuljanin.one.ring.core.testing.FakeRingCore
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

class AsleepSignalRepositoryTest {
    private suspend fun counts(json: String) =
        DefaultAsleepSignalRepository(FakeRingCore(asleepSignal = json), dbPath = "/fake/ring.db").counts()

    private suspend fun failure(json: String) = assertIs<RingError.Query>(counts(json).exceptionOrNull())

    @Test
    fun readsEveryValueWithItsAverages() = runTest {
        assertEquals(
            listOf(AsleepSignal(1, 70, 52.5, 0.5), AsleepSignal(2, 3, null, 4.0)),
            counts(
                """{"values":[
                    {"value":1,"count":70,"hr_bpm":52.5,"motion_count":0.5},
                    {"value":2,"count":3,"hr_bpm":null,"motion_count":4.0},
                    {"count":9}]}""",
            ).getOrThrow(),
        )
    }

    @Test
    fun noReadingsAndUnreadableAreNotTheSame() = runTest {
        assertEquals(emptyList(), counts("""{"values":[]}""").getOrThrow())
        failure("""{"values":null}""")
        failure("{}")
    }

    @Test
    fun errorsNeverShowTheDatabasePathOrTheData() = runTest {
        val sqlite = failure("""{"error":"unable to open database file: /data/user/ring.db"}""")
        assertEquals("unable to open database file", sqlite.message)

        val garbled = failure("""{"values":[{"count":"forty"}]}""")
        assertFalse("forty" in garbled.message.orEmpty())
    }

    @Test
    fun demoDataHasIt() = runTest {
        assertEquals(listOf(0, 1), counts(SyntheticAsleepSignal.json()).getOrThrow().map { it.value })
    }
}
