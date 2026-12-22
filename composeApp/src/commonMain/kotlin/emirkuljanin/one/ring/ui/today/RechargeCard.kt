package emirkuljanin.one.ring.ui.today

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

/** Our own recovery score, still a beta: the owner hasn't accepted its formula yet (docs/scores.md → Recharge). */
@Composable
internal fun Recharge(card: RechargeCard) = Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Recharge", Modifier.alignByBaseline(), style = MaterialTheme.typography.titleMedium)
            Text(
                "beta",
                Modifier.alignByBaseline(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(card.night, style = MaterialTheme.typography.bodyMedium)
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
