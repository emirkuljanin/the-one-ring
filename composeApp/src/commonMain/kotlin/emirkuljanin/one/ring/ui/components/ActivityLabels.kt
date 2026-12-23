package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.core.domain.model.ActivityDay
import emirkuljanin.one.ring.ui.charts.groupedDigits
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.unit_kcal
import emirkuljanin.one.ring.ui.resources.unit_km
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.uiText
import kotlin.math.roundToInt

// Wording that the Activity tab and Today share.

private const val METRES_PER_TENTH_KM = 100

/** "8,200". */
internal fun countLabel(count: Int?): UiText = count?.let(::groupedDigits) ?: DASH

internal fun kcalLabel(kcal: Int?): UiText = kcal?.let { uiText(Res.string.unit_kcal, countLabel(it)) } ?: DASH

/** "6.2 km". */
internal fun ActivityDay.distanceLabel(): UiText = distanceM?.let {
    uiText(Res.string.unit_km, tenthsLabel((it / METRES_PER_TENTH_KM).roundToInt()))
} ?: DASH
