package emirkuljanin.one.ring.ui.charts

import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.number_thousands
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.asUiText
import emirkuljanin.one.ring.ui.text.uiText

private const val THOUSAND = 1_000
private const val THOUSANDS_DIGITS = 3

/** "8,200" or "8 200". For counts and axis values, which are never negative. */
internal fun groupedDigits(count: Int): UiText = if (count < THOUSAND) {
    count.toString().asUiText()
} else {
    val rest = (count % THOUSAND).toString().padStart(THOUSANDS_DIGITS, '0')
    uiText(Res.string.number_thousands, groupedDigits(count / THOUSAND), rest)
}
