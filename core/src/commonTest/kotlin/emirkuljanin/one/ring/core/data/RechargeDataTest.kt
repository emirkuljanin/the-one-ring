package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.data.dto.SummaryDto
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.scoring.recharge
import emirkuljanin.one.ring.core.testing.syntheticSummaryJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** The fields only Recharge uses, and the score on demo data. */
class RechargeDataTest {
    private fun summary(json: String): Summary = JsonFormat.decodeFromString<SummaryDto>(json).toDomain()

    @Test
    fun readsTemperatureBreathingAndTheSleepNeed() {
        val summary = summary(
            """{"nights":[{"wake_ymd":"2026-12-18","skin_temp":34.1,"breath_rate":14.6}],
                "sleep_debt":{"need_h":7.75,"debt_min":90}}""",
        )
        assertEquals(34.1, summary.nights.single().skinTemperatureC)
        assertEquals(14.6, summary.nights.single().breathsPerMin)
        assertEquals(7.75, summary.sleepNeedHours)
    }

    @Test
    fun withoutThemTheyAreUnknown() {
        val summary = summary("""{"nights":[{"wake_ymd":"2026-12-18"}],"sleep_debt":{"need_h":0}}""")
        assertNull(summary.nights.single().skinTemperatureC)
        assertNull(summary.nights.single().breathsPerMin)
        assertNull(summary.sleepNeedHours, "nothing to reach isn't a target")
        assertNull(summary("""{"nights":[]}""").sleepNeedHours)
    }

    @Test
    fun demoDataHasAFullScore() {
        val score = summary(syntheticSummaryJson()).recharge()
        assertNotNull(score.value)
        assertEquals(1.0, score.confidence)
        assertEquals(emptyList(), score.contributors.filter { it.points == null })
    }
}
