package emirkuljanin.one.ring.ui.components

import emirkuljanin.one.ring.ui.text.english

/** The value and the comparison. */
internal fun UsualComparison.english(): Pair<String, String> = value.english() to comparison.english()

/** The name, the detail and the points. */
internal fun Mover.english(): Triple<String, String, String> = Triple(name.english(), detail.english(), points)

/** Without the movers and notes: the title, the date, the score and the explanation. */
internal fun ScoreCard.english(): List<String?> =
    listOf(title.english(), date?.english(), score.english(), explanation.english())
