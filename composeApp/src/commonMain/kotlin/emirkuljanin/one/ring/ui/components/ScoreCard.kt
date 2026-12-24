package emirkuljanin.one.ring.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.score_beta
import emirkuljanin.one.ring.ui.resources.score_what_moved_it
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.asString
import org.jetbrains.compose.resources.stringResource

/** One of our own scores (docs/scores.md), as the UI shows it. */
data class ScoreCard(
    val title: UiText,
    /** Which night or day this is. `null` where the screen already says so. */
    val date: UiText?,
    /** "78", or "—" when there is none: [explanation] says why. */
    val score: UiText,
    val explanation: UiText,
    /** What moved it by a point, after rounding, or more. The biggest first. */
    val movers: List<Mover> = emptyList(),
    val notes: List<UiText> = emptyList(),
)

/** One line of "What moved it": "HRV", "48 ms, −6 ms vs usual" and "−5". */
data class Mover(
    val name: UiText,
    val detail: UiText,
    val points: String,
)

/** "beta" until the owner accepts the formulas. [link] is for a screen that shows it in short. */
@Composable
internal fun Score(card: ScoreCard, link: CardLink? = null) = LinkCard(link) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LinkTitle(link) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(card.title.asString(), Modifier.alignByBaseline(), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(Res.string.score_beta),
                    Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        card.date?.let { Text(it.asString(), style = MaterialTheme.typography.bodyMedium) }
        // On a card that can be tapped the score belongs to the button: a group of its own would be left out of it.
        Column(if (link == null) Modifier.semantics(mergeDescendants = true) {} else Modifier) {
            Text(card.score.asString(), style = MaterialTheme.typography.displaySmall)
            Text(card.explanation.asString(), style = MaterialTheme.typography.bodyMedium)
        }
        if (card.movers.isNotEmpty()) {
            Text(stringResource(Res.string.score_what_moved_it), style = MaterialTheme.typography.titleSmall)
            card.movers.forEach { MoverRow(it) }
        }
        card.notes.forEach { Text(it.asString(), style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun MoverRow(mover: Mover) = Row(
    modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(mover.name.asString(), style = MaterialTheme.typography.bodyMedium)
        Text(mover.detail.asString(), style = MaterialTheme.typography.bodySmall)
    }
    Text(mover.points, style = MaterialTheme.typography.titleMedium)
}
