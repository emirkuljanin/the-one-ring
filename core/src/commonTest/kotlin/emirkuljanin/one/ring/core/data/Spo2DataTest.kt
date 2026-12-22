package emirkuljanin.one.ring.core.data

import emirkuljanin.one.ring.core.data.dto.SummaryDto
import emirkuljanin.one.ring.core.domain.model.Summary
import emirkuljanin.one.ring.core.domain.model.TimedValue
import emirkuljanin.one.ring.core.domain.model.stretches
import emirkuljanin.one.ring.core.testing.syntheticSummaryJson
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Spo2DataTest {
    private fun summary(json: String): Summary = JsonFormat.decodeFromString<SummaryDto>(json).toDomain()

    @Test
    fun readsTheCurveInTimeOrder() {
        val night = summary(
            """{"nights":[{"wake_ymd":"2026-12-18","spo2_mean":96.0,"series_t":{"hr":[[1,50]],
                "spo2":[[1797500120.0,96],[1797500000.0,97.0],[1797500240,null],[]]}}]}""",
        ).nights.single()

        assertEquals(listOf(TimedValue(1_797_500_000, 97.0), TimedValue(1_797_500_120, 96.0)), night.spo2Curve)
    }

    @Test
    fun knowsWhetherTheRingMeasuresSpo2() {
        fun device(measuring: String) = summary("""{"nights":[],"device":{"measuring":[$measuring]}}""")

        val heartRateOn = """{"name":"Daytime HR","on":true,"feature":"daytime_hr"}"""
        assertEquals(false, device("""$heartRateOn,{"name":"SpO2","on":false,"feature":"spo2"}""").spo2MeasurementOn)
        assertEquals(true, device("""{"name":"SpO2","on":true,"feature":"spo2"}""").spo2MeasurementOn)
        assertNull(device(heartRateOn).spo2MeasurementOn)
        assertNull(summary("""{"nights":[]}""").spo2MeasurementOn)
    }

    @Test
    fun moreThanTenMinutesWithoutASampleIsAGap() {
        val samples = listOf(0L, 600L, 1201L, 1300L).map { TimedValue(it, 96.0) }

        assertEquals(
            listOf(listOf(0L, 600L), listOf(1201L, 1300L)),
            samples.stretches().map { s ->
                s.map { it.unixS }
            },
        )
        assertEquals(emptyList(), emptyList<TimedValue>().stretches())
    }

    @Test
    fun demoCurvesMatchTheirAverageAndStayInsideTheNight() {
        val nights = summary(syntheticSummaryJson(nights = 30)).mainSleeps

        assertEquals(5, nights.count { it.spo2Percent == null }, "the generated stretch with SpO2 off")
        nights.forEach { night ->
            assertEquals(night.spo2Percent == null, night.spo2Curve.isEmpty())
            if (night.spo2Curve.isEmpty()) return@forEach
            assertEquals(night.spo2Percent, night.spo2Curve.map { it.value }.average().roundToInt().toDouble())
            assertTrue(night.spo2Curve.all { it.unixS in night.startUnixS!!..night.endUnixS!! })
        }
        assertTrue(nights.any { it.spo2Curve.stretches().size > 1 })
    }
}
