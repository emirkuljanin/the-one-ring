package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.data.dto.SummaryDto
import emirkuljanin.one.ring.core.domain.model.AsleepSignal
import emirkuljanin.one.ring.core.testing.syntheticSummaryJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AsleepSignalDataTest {
    private fun signal(json: String) = JsonFormat.decodeFromString<SummaryDto>(json).toDomain().asleepSignal

    @Test
    fun readsEveryValueWithItsAverages() {
        assertEquals(
            listOf(AsleepSignal(1, 70, 52.5, 0.5), AsleepSignal(2, 3, null, 4.0)),
            signal(
                """{"nights":[],"asleep_signal":[
                    {"value":1,"count":70,"hr_bpm":52.5,"motion_count":0.5},
                    {"value":2,"count":3,"hr_bpm":null,"motion_count":4.0},
                    {"count":9}]}""",
            ),
        )
    }

    @Test
    fun noReadingsAndUnreadableAreNotTheSame() {
        assertEquals(emptyList(), signal("""{"nights":[],"asleep_signal":[]}"""))
        assertNull(signal("""{"nights":[],"asleep_signal":null}"""))
        assertNull(signal("""{"nights":[]}"""))
    }

    @Test
    fun demoDataHasIt() = assertEquals(listOf(0, 1), signal(syntheticSummaryJson())?.map { it.value })
}
