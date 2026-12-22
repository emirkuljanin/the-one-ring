package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.core.domain.model.ActivityDay
import kotlin.math.roundToInt

// Wording that the Activity tab and Today share.

private const val THOUSANDS_DIGITS = 3
private const val METRES_PER_TENTH_KM = 100
private const val TENTHS = 10

/** "8,200", without platform number formatters. */
internal fun countLabel(count: Int?): String =
    count?.toString()?.reversed()?.chunked(THOUSANDS_DIGITS)?.joinToString(",")?.reversed() ?: DASH

internal fun kcalLabel(kcal: Int?): String = kcal?.let { "${countLabel(it)} kcal" } ?: DASH

/** "6.2 km". */
internal fun ActivityDay.distanceLabel(): String = distanceM?.let {
    val tenths = (it / METRES_PER_TENTH_KM).roundToInt()
    "${tenths / TENTHS}.${tenths % TENTHS} km"
} ?: DASH
