package emirkuljanin.one.ring.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** One of our own scores (docs/scores.md), as the UI shows it. */
data class ScoreCard(
    val title: String,
    /** Which night or day this is. `null` where the screen already says so. */
    val date: String?,
    /** "78", or "—" when there is none: [explanation] says why. */
    val score: String,
    val explanation: String,
    /** What moved it by a point, after rounding, or more. The biggest first. */
    val movers: List<Mover> = emptyList(),
    val notes: List<String> = emptyList(),
)

/** One line of "What moved it": "HRV", "48 ms, −6 ms vs usual" and "−5". */
data class Mover(
    val name: String,
    val detail: String,
    val points: String,
)

/** "beta" until the owner accepts the formulas. */
@Composable
internal fun Score(card: ScoreCard) = Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(card.title, Modifier.alignByBaseline(), style = MaterialTheme.typography.titleMedium)
            Text(
                "beta",
                Modifier.alignByBaseline(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        card.date?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        Column(Modifier.semantics(mergeDescendants = true) {}) {
            Text(card.score, style = MaterialTheme.typography.displaySmall)
            Text(card.explanation, style = MaterialTheme.typography.bodyMedium)
        }
        if (card.movers.isNotEmpty()) {
            Text("What moved it", style = MaterialTheme.typography.titleSmall)
            card.movers.forEach { MoverRow(it) }
        }
        card.notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun MoverRow(mover: Mover) = Row(
    modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(mover.name, style = MaterialTheme.typography.bodyMedium)
        Text(mover.detail, style = MaterialTheme.typography.bodySmall)
    }
    Text(mover.points, style = MaterialTheme.typography.titleMedium)
}
