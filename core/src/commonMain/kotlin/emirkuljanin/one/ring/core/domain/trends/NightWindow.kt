package emirkuljanin.one.ring.core.domain.trends

import emirkuljanin.one.ring.core.domain.model.Night
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus

/** One wake date of a window. [night] is `null` when there's no main sleep: a gap, never a zero. */
data class NightSlot(
    val wakeDate: LocalDate,
    val night: Night?,
)

/**
 * The last [nights] wake dates up to and including [today], oldest first
 * (docs/product.md: windows end at today's wake date, and missing nights are gaps).
 */
fun nightWindow(mainSleeps: List<Night>, today: LocalDate, nights: Int): List<NightSlot> {
    val byDate = mainSleeps.associateBy { it.wakeDate }
    return (nights - 1 downTo 0).map { daysAgo ->
        val date = today.minus(DatePeriod(days = daysAgo))
        NightSlot(date, byDate[date])
    }
}
