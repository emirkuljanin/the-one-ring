package emirkuljanin.one.ring.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import emirkuljanin.one.ring.ui.resources.Res
import emirkuljanin.one.ring.ui.resources.demo_data
import emirkuljanin.one.ring.ui.text.UiText
import emirkuljanin.one.ring.ui.text.asString
import org.jetbrains.compose.resources.stringResource

/** A tab's title. Made-up nights are always marked, so they never pass for real ones. */
@Composable
internal fun ScreenTitle(title: String, isDemo: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        if (isDemo) AssistChip(onClick = {}, label = { Text(stringResource(Res.string.demo_data)) })
    }
}

/** One labelled value on a card. */
@Composable
internal fun Metric(label: String, value: UiText) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value.asString(), style = MaterialTheme.typography.titleLarge)
    }
}
