package emirkuljanin.one.ring.ui.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.components.ProblemText
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.reminders_detail
import emirkuljanin.one.ring.ui.resources.reminders_detail_expiry
import emirkuljanin.one.ring.ui.resources.reminders_title
import emirkuljanin.one.ring.ui.text.asString
import org.jetbrains.compose.resources.stringResource

/** The Device tab's "Reminders" section: one switch, and on an iPhone also how long this install opens. */
@Composable
fun RemindersCard(state: RemindersUiState, onSwitch: (on: Boolean) -> Unit) {
    val detail = if (state.expiry == null) Res.string.reminders_detail else Res.string.reminders_detail_expiry
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .toggleable(state.isOn, enabled = state.isEnabled, role = Role.Switch, onValueChange = onSwitch)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(Res.string.reminders_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(detail), style = MaterialTheme.typography.bodySmall)
                state.expiry?.let { Text(it.asString(), style = MaterialTheme.typography.bodyMedium) }
                state.problem?.let { ProblemText(it.asString()) }
            }
            Switch(checked = state.isOn, onCheckedChange = null, enabled = state.isEnabled)
        }
    }
}
