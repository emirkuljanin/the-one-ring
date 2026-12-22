package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.core.domain.model.ActivityDay
import emirkuljanin.one.ring.ui.charts.groupedDigits
import kotlin.math.roundToInt

// Wording that the Activity tab and Today share.

private const val METRES_PER_TENTH_KM = 100
private const val TENTHS = 10

/** "8,200". */
internal fun countLabel(count: Int?): String = count?.let(::groupedDigits) ?: DASH

internal fun kcalLabel(kcal: Int?): String = kcal?.let { "${countLabel(it)} kcal" } ?: DASH

/** "6.2 km". */
internal fun ActivityDay.distanceLabel(): String = distanceM?.let {
    val tenths = (it / METRES_PER_TENTH_KM).roundToInt()
    "${tenths / TENTHS}.${tenths % TENTHS} km"
} ?: DASH
